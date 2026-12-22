package com.spring.app.payload.bo;

/** types/myprofile.ts ProfileData. user_id is the login ID. */
public record ProfileResponse(
        String fullName,
        String userEmail,
        String companyName,
        String profilePicture,
        String mobileNumber,
        String userId
) {
}
