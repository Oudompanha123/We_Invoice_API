package com.spring.app.controller.bo;

import com.spring.app.common.AbstractRestController;
import com.spring.app.common.ApiResponse;
import com.spring.app.helper.CurrentUser;
import com.spring.app.payload.EmptyJson;
import com.spring.app.payload.bo.ChangePasswordRequest;
import com.spring.app.payload.bo.ProfileResponse;
import com.spring.app.service.bo.ProfileService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/bo/v1/profile")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "BO Profile", description = "Settings > My Profile")
public class ProfileController extends AbstractRestController {

    private final ProfileService profileService;

    @Operation(summary = "Get my profile (PROF-0100)")
    @GetMapping
    public ResponseEntity<ApiResponse<ProfileResponse>> getProfile() {
        return ok(profileService.getProfile(CurrentUser.get().userId()));
    }

    @Operation(summary = "Update my profile (PROF-0200)",
            description = "Multipart: 'payload' is the profile as a JSON string, 'file' an optional profile picture")
    @PatchMapping(value = "/update", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<ProfileResponse>> updateProfile(
            @RequestParam("payload") String payload,
            @RequestParam(value = "file", required = false) MultipartFile file) {
        return ok(profileService.updateProfile(CurrentUser.get().userId(), payload, file), "Profile updated");
    }

    @Operation(summary = "Change my password (PROF-0300)")
    @PatchMapping("/update-password")
    public ResponseEntity<ApiResponse<EmptyJson>> changePassword(@Valid @RequestBody ChangePasswordRequest request) {
        profileService.changePassword(CurrentUser.get().userId(), request);
        return ok("Password changed");
    }
}
