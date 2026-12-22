package com.spring.app.controller.openapi;

import com.spring.app.common.AbstractRestController;
import com.spring.app.common.ApiResponse;
import com.spring.app.domain.client.ApiClient;
import com.spring.app.exception.BusinessException;
import com.spring.app.payload.client.ConnectRequest;
import com.spring.app.payload.client.ConnectResponse;
import com.spring.app.payload.client.RevokeRequest;
import com.spring.app.payload.client.RevokeResponse;
import com.spring.app.payload.openapi.ErpTokenRequest;
import com.spring.app.payload.openapi.ErpTokenResponse;
import com.spring.app.service.client.ClientConnectService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;

import static org.springframework.web.util.HtmlUtils.htmlEscape;

/**
 * Open API for third-party client apps: client token, the company sign-in popup
 * (authorize), connect and revoke. Used by the web UI's /connect demo page.
 */
@RestController
@RequestMapping("/openapi/api/client/v1/auth")
@RequiredArgsConstructor
@Tag(name = "Open API for client apps", description = "Connect a company's We-Invoice account to a client app")
public class ClientAuthController extends AbstractRestController {

    private final ClientConnectService connectService;

    @Operation(summary = "Get a client app token with client_id and client_secret")
    @PostMapping("/token")
    public ResponseEntity<ApiResponse<ErpTokenResponse>> token(@Valid @RequestBody ErpTokenRequest request) {
        return ok(connectService.issueToken(request));
    }

    @Operation(summary = "Sign-in page for the company (opened in a popup)",
            description = "After sign-in the browser is redirected to redirectUrl?code=..., which must be registered for the client")
    @GetMapping(value = "/authorize", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> authorizePage(@RequestParam(required = false) String clientId,
                                                @RequestParam(required = false) String redirectUrl) {
        try {
            ApiClient client = connectService.checkAuthorizeRequest(clientId, redirectUrl);
            return html(HttpStatus.OK, signInPage(client.getName(), clientId, redirectUrl, null, ""));
        } catch (BusinessException e) {
            return html(HttpStatus.BAD_REQUEST, errorPage(e.getMessage()));
        }
    }

    @Operation(summary = "Submit the sign-in page")
    @PostMapping(value = "/authorize", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE,
            produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> authorize(@RequestParam(required = false) String clientId,
                                            @RequestParam(required = false) String redirectUrl,
                                            @RequestParam(name = "user_id", required = false) String userId,
                                            @RequestParam(required = false) String password) {
        ApiClient client;
        try {
            client = connectService.checkAuthorizeRequest(clientId, redirectUrl);
        } catch (BusinessException e) {
            return html(HttpStatus.BAD_REQUEST, errorPage(e.getMessage()));
        }
        if (userId == null || userId.isBlank() || password == null || password.isEmpty()) {
            return html(HttpStatus.BAD_REQUEST,
                    signInPage(client.getName(), clientId, redirectUrl, "Enter your user ID and password", userId));
        }
        try {
            String target = connectService.authorize(clientId, redirectUrl, userId.trim(), password);
            return ResponseEntity.status(HttpStatus.FOUND).header(HttpHeaders.LOCATION, target).build();
        } catch (BusinessException e) {
            return html(HttpStatus.BAD_REQUEST, signInPage(client.getName(), clientId, redirectUrl, e.getMessage(), userId));
        }
    }

    @Operation(summary = "Exchange the sign-in code for a connection (member_id)")
    @SecurityRequirement(name = "bearerAuth")
    @PostMapping("/connect")
    public ResponseEntity<ApiResponse<ConnectResponse>> connect(JwtAuthenticationToken authentication,
                                                                @Valid @RequestBody ConnectRequest request) {
        return ok(connectService.connect(authentication.getToken(), request.code()));
    }

    @Operation(summary = "Disconnect a member")
    @SecurityRequirement(name = "bearerAuth")
    @PostMapping("/revoke")
    public ResponseEntity<ApiResponse<RevokeResponse>> revoke(JwtAuthenticationToken authentication,
                                                              @Valid @RequestBody RevokeRequest request) {
        return ok(connectService.revoke(authentication.getToken(), request.memberId()));
    }

    private static ResponseEntity<String> html(HttpStatus status, String body) {
        return ResponseEntity.status(status)
                .contentType(new MediaType(MediaType.TEXT_HTML, java.nio.charset.StandardCharsets.UTF_8))
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(body);
    }

    private static String signInPage(String appName, String clientId, String redirectUrl, String error, String userId) {
        String errorHtml = error == null ? "" : "<p class=\"error\" role=\"alert\">" + htmlEscape(error) + "</p>";
        return page("Connect to We-Invoice", """
                <h1>Connect to We-Invoice</h1>
                <p><strong>%s</strong> wants to read your company's invoices.</p>
                %s
                <form method="post" action="authorize">
                  <input type="hidden" name="clientId" value="%s">
                  <input type="hidden" name="redirectUrl" value="%s">
                  <label for="user_id">User ID</label>
                  <input id="user_id" name="user_id" value="%s" autocomplete="username" required autofocus>
                  <label for="password">Password</label>
                  <input id="password" name="password" type="password" autocomplete="current-password" required>
                  <button type="submit">Sign in and connect</button>
                </form>
                <p class="hint">You can disconnect at any time from the application.</p>
                """.formatted(htmlEscape(appName), errorHtml, htmlEscape(clientId), htmlEscape(redirectUrl),
                htmlEscape(userId == null ? "" : userId)));
    }

    private static String errorPage(String message) {
        return page("Cannot connect", "<h1>Cannot connect</h1><p class=\"error\" role=\"alert\">"
                + htmlEscape(message) + "</p><p class=\"hint\">Close this window and try again from the application.</p>");
    }

    private static String page(String title, String body) {
        return """
                <!DOCTYPE html>
                <html lang="en"><head><meta charset="utf-8">
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <title>%s</title>
                <style>
                  body{font-family:system-ui,-apple-system,"Segoe UI",sans-serif;background:#f5f6f8;color:#1f2328;margin:0;
                       display:flex;align-items:center;justify-content:center;min-height:100vh}
                  main{background:#fff;border:1px solid #d8dde3;border-radius:8px;padding:28px 32px;width:100%%;max-width:380px}
                  h1{font-size:20px;margin:0 0 12px} p{line-height:1.5;margin:0 0 16px}
                  label{display:block;font-size:14px;font-weight:600;margin:12px 0 4px}
                  input{box-sizing:border-box;width:100%%;padding:9px 10px;border:1px solid #b9c0c8;border-radius:6px;font-size:15px}
                  input:focus{outline:2px solid #0b5fff;outline-offset:1px}
                  button{margin-top:20px;width:100%%;padding:10px;border:0;border-radius:6px;background:#0b5fff;color:#fff;
                         font-size:15px;font-weight:600;cursor:pointer}
                  button:focus-visible{outline:2px solid #1f2328;outline-offset:2px}
                  .error{color:#b3261e;background:#fdecea;border-radius:6px;padding:8px 10px}
                  .hint{color:#57606a;font-size:13px;margin-top:16px}
                </style></head>
                <body><main>%s</main></body></html>
                """.formatted(htmlEscape(title), body);
    }
}
