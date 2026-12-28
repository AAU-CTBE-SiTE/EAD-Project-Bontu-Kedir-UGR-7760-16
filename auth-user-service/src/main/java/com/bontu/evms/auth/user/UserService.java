package com.bontu.evms.auth.user;

import com.bontu.evms.auth.security.JwtService;
import com.bontu.evms.auth.user.dto.AuthResponse;
import com.bontu.evms.auth.user.dto.LoginRequest;
import com.bontu.evms.auth.user.dto.RegisterRequest;
import com.bontu.evms.auth.user.dto.UpdateProfileRequest;
import com.bontu.evms.auth.user.dto.UserResponse;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class UserService {

    private static final int BCRYPT_MAX_BYTES = 72;

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;

    public UserService(UserRepository users, PasswordEncoder passwordEncoder,
                       AuthenticationManager authenticationManager, JwtService jwtService) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
    }

    @Transactional
    public UserResponse register(RegisterRequest request) {
        String email = normalize(request.email());
        if (tooLongForBcrypt(request.password())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password is longer than 72 bytes");
        }
        if (users.existsByEmail(email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email is already registered");
        }
        User user = new User(request.fullName().strip(), email,
                passwordEncoder.encode(request.password()), request.phoneNumber(), Role.VOLUNTEER);
        return UserResponse.from(users.saveAndFlush(user));
    }

    public AuthResponse login(LoginRequest request) {
        String email = normalize(request.email());
        if (tooLongForBcrypt(request.password())) {
            throw new BadCredentialsException("Bad credentials");
        }
        authenticationManager.authenticate(new UsernamePasswordAuthenticationToken(email, request.password()));
        User user = users.findByEmail(email).orElseThrow(() -> new BadCredentialsException("Bad credentials"));
        return new AuthResponse(jwtService.createToken(user), "Bearer",
                jwtService.lifetimeSeconds(), UserResponse.from(user));
    }

    @Transactional(readOnly = true)
    public UserResponse getById(Long id) {
        return UserResponse.from(find(id));
    }

    @Transactional
    public UserResponse updateProfile(Long id, UpdateProfileRequest request) {
        User user = find(id);
        user.updateProfile(request.fullName().strip(), request.phoneNumber());
        return UserResponse.from(users.saveAndFlush(user));
    }

    @Transactional
    public UserResponse changeRole(Long actingAdminId, Long targetId, Role role) {
        if (actingAdminId.equals(targetId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "You cannot change your own role");
        }
        User user = find(targetId);
        user.changeRole(role);
        return UserResponse.from(users.saveAndFlush(user));
    }

    @Transactional
    public void createAdminIfMissing(String rawEmail, String password) {
        String email = normalize(rawEmail);
        if (users.existsByEmail(email)) {
            return;
        }
        if (password.length() < 12 || tooLongForBcrypt(password)) {
            throw new IllegalStateException("ADMIN_PASSWORD must be 12 characters or more, at most 72 bytes");
        }
        users.save(new User("Administrator", email, passwordEncoder.encode(password), null, Role.ADMIN));
    }

    private User find(Long id) {
        return users.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
    }

    private static String normalize(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }

    private static boolean tooLongForBcrypt(String password) {
        return password.getBytes(StandardCharsets.UTF_8).length > BCRYPT_MAX_BYTES;
    }
}
