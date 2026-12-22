package com.spring.app.api;

import com.spring.app.support.IntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;

import java.util.Base64;
import java.util.Map;

import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ProfileApiTest extends IntegrationTestBase {

    /** 1x1 PNG */
    private static final byte[] PNG = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==");

    private String payload(String email, String mobile) throws Exception {
        return json(Map.of("full_name", "Sok Dara", "company_name", "Acme Co., Ltd",
                "user_email", email, "mobile_number", mobile, "user_id", "ignored"));
    }

    private org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder update(String token) {
        var request = multipart(HttpMethod.PATCH, "/api/bo/v1/profile/update");
        request.header("Authorization", bearer(token));
        return request;
    }

    @Test
    void updateProfileWithPicture() throws Exception {
        Company company = registerCompany();
        String email = unique("owner") + "@acme.example";

        mvc.perform(update(company.token())
                        .file(new MockMultipartFile("file", "me.png", "image/png", PNG))
                        .param("payload", payload(email, "012345678")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user_email").value(email))
                .andExpect(jsonPath("$.data.mobile_number").value("012345678"))
                .andExpect(jsonPath("$.data.user_id").value(company.userId())) // read-only
                .andExpect(jsonPath("$.data.profile_picture").value(startsWith("http://localhost/api/v1/image/")));

        mvc.perform(get("/api/bo/v1/profile").header("Authorization", bearer(company.token())))
                .andExpect(jsonPath("$.data.full_name").value("Sok Dara"));
    }

    @Test
    void onlyImagesAreAccepted() throws Exception {
        Company company = registerCompany();
        mvc.perform(update(company.token())
                        .file(new MockMultipartFile("file", "x.html", "text/html", "<script>".getBytes()))
                        .param("payload", payload(unique("a") + "@b.co", "012345678")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status.message").value("Profile picture must be a PNG, JPEG, GIF or WebP image"));
        // Renamed to .png but still declared as HTML
        mvc.perform(update(company.token())
                        .file(new MockMultipartFile("file", "x.png", "text/html", "<script>".getBytes()))
                        .param("payload", payload(unique("a") + "@b.co", "012345678")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void validationAndEmailUniqueness() throws Exception {
        Company a = registerCompany();
        Company b = registerCompany();
        String email = unique("taken") + "@acme.example";

        mvc.perform(update(a.token()).param("payload", payload(email, "999")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status.message").value("Mobile number is invalid"));

        mvc.perform(update(a.token()).param("payload", payload(email, "012345678")))
                .andExpect(status().isOk());
        mvc.perform(update(b.token()).param("payload", payload(email.toUpperCase(), "012345678")))
                .andExpect(status().isConflict());
    }

    @Test
    void changePassword() throws Exception {
        Company company = registerCompany();

        mvc.perform(patch("/api/bo/v1/profile/update-password")
                        .header("Authorization", bearer(company.token()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("old_password", COMPANY_PASSWORD,
                                "new_password", "Better@2027", "confirm_password", "Other@2027"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status.message").value("New password and confirm password do not match"));

        mvc.perform(patch("/api/bo/v1/profile/update-password")
                        .header("Authorization", bearer(company.token()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("old_password", "wrong",
                                "new_password", "Better@2027", "confirm_password", "Better@2027"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status.message").value("Current password is incorrect"));

        mvc.perform(patch("/api/bo/v1/profile/update-password")
                        .header("Authorization", bearer(company.token()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("old_password", COMPANY_PASSWORD,
                                "new_password", "Better@2027", "confirm_password", "Better@2027"))))
                .andExpect(status().isOk());

        login(company.userId(), "Better@2027");
    }
}
