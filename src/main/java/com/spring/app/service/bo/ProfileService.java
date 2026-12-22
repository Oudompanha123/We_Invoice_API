package com.spring.app.service.bo;

import com.spring.app.domain.user.User;
import com.spring.app.domain.user.UserRepository;
import com.spring.app.exception.BusinessException;
import com.spring.app.payload.bo.ChangePasswordRequest;
import com.spring.app.payload.bo.ProfileResponse;
import com.spring.app.payload.bo.ProfileUpdateRequest;
import com.spring.app.security.ratelimit.LoginAttemptLimiter;
import com.spring.app.service.file.FileStorageService;
import com.spring.app.util.ImageUtil;
import com.spring.app.util.ObjectUtils;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Comparator;
import java.util.Locale;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Slf4j
public class ProfileService {

    private static final Set<String> IMAGE_TYPES = Set.of("image/png", "image/jpeg", "image/gif", "image/webp");
    private static final Set<String> IMAGE_EXTENSIONS = Set.of("png", "jpg", "jpeg", "gif", "webp");
    private static final long MAX_IMAGE_BYTES = 5 * 1024 * 1024;

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final FileStorageService fileStorageService;
    private final ImageUtil imageUtil;
    private final ObjectUtils objectUtils;
    private final Validator validator;
    private final LoginAttemptLimiter limiter;

    @Transactional(readOnly = true)
    public ProfileResponse getProfile(Long userId) {
        return toResponse(loadUser(userId));
    }

    @Transactional
    public ProfileResponse updateProfile(Long userId, String payloadJson, MultipartFile file) {
        if (payloadJson == null || payloadJson.isBlank()) {
            throw new BusinessException("payload is required", "MISSING_PARAMETER");
        }
        ProfileUpdateRequest request = objectUtils.fromJson(payloadJson, ProfileUpdateRequest.class);
        validate(request);

        User user = loadUser(userId);
        String email = request.userEmail().trim();
        if (userRepository.existsByEmailIgnoreCaseAndUserIdNot(email, userId)) {
            throw BusinessException.alreadyExists("User", "email", email);
        }

        user.setFullName(request.fullName().trim());
        user.setCompanyName(request.companyName().trim());
        user.setEmail(email);
        user.setPhone(request.mobileNumber().trim());

        if (file != null && !file.isEmpty()) {
            checkImage(file);
            try {
                user.setProfileImage(fileStorageService.storeImage(file, user.getProfileImage()));
            } catch (IOException e) {
                log.error("Profile picture upload failed for user {}", userId, e);
                throw new BusinessException("Failed to upload profile picture");
            }
        }
        return toResponse(user);
    }

    @Transactional
    public void changePassword(Long userId, ChangePasswordRequest request) {
        if (!request.newPassword().equals(request.confirmPassword())) {
            throw new BusinessException("New password and confirm password do not match", "PASSWORD_MISMATCH");
        }
        User user = loadUser(userId);
        // Someone holding a session must not be able to guess the current password
        String account = String.valueOf(userId);
        limiter.check(LoginAttemptLimiter.Scope.PASSWORD_CHANGE, account);
        if (!passwordEncoder.matches(request.oldPassword(), user.getPassword())) {
            limiter.failed(LoginAttemptLimiter.Scope.PASSWORD_CHANGE, account);
            throw new BusinessException("Current password is incorrect", "INVALID_PASSWORD");
        }
        if (passwordEncoder.matches(request.newPassword(), user.getPassword())) {
            throw new BusinessException("New password must be different from the current password", "PASSWORD_REUSED");
        }
        limiter.succeeded(LoginAttemptLimiter.Scope.PASSWORD_CHANGE, account);
        user.setPassword(passwordEncoder.encode(request.newPassword()));
        log.info("Password changed for user {}", userId);
    }

    private User loadUser(Long userId) {
        return userRepository.findByUserId(userId)
                .orElseThrow(() -> BusinessException.notFound("User"));
    }

    private void validate(ProfileUpdateRequest request) {
        Set<ConstraintViolation<ProfileUpdateRequest>> violations = validator.validate(request);
        violations.stream()
                .min(Comparator.comparing(v -> v.getPropertyPath().toString()))
                .ifPresent(v -> {
                    throw new BusinessException(v.getMessage(), "VALIDATION_FAILED");
                });
    }

    /** Only images: anything else would be served back from the API's own origin. */
    private void checkImage(MultipartFile file) {
        if (file.getSize() > MAX_IMAGE_BYTES) {
            throw new BusinessException("Profile picture must be 5 MB or smaller", "FILE_TOO_LARGE");
        }
        String name = file.getOriginalFilename();
        String ext = name == null || !name.contains(".") ? "" : name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        String type = file.getContentType() == null ? "" : file.getContentType().toLowerCase(Locale.ROOT);
        if (!IMAGE_EXTENSIONS.contains(ext) || !IMAGE_TYPES.contains(type)) {
            throw new BusinessException("Profile picture must be a PNG, JPEG, GIF or WebP image", "INVALID_FILE_TYPE");
        }
    }

    private ProfileResponse toResponse(User user) {
        return new ProfileResponse(
                user.getFullName(),
                user.getEmail(),
                user.getCompanyName(),
                user.getProfileImage() == null ? null : imageUtil.getImage(user.getProfileImage()),
                user.getPhone(),
                user.getUsername()
        );
    }
}
