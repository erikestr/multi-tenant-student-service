package dev.erikestr.security.auth.service;

import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import dev.erikestr.security.auth.dto.AuthResponseDto;
import dev.erikestr.security.auth.dto.LoginRequestDto;
import dev.erikestr.security.auth.dto.RegisterRequestDto;
import dev.erikestr.security.auth.exception.EmailAlreadyRegisteredException;
import dev.erikestr.security.auth.exception.UsernameAlreadyTakenException;
import dev.erikestr.security.jwt.JwtService;
import dev.erikestr.security.security.user.model.Role;
import dev.erikestr.security.security.user.model.User;
import dev.erikestr.security.security.user.repository.UserRepository;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;

    public AuthService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            AuthenticationManager authenticationManager,
            JwtService jwtService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;

    }

    // The existsBy checks below only exist to return a friendly 409.
    // The real guarantee is the unique constraint on the users table: under
    // concurrency both requests can pass the check, and the loser hits a
    // DataIntegrityViolationException handled in GlobalExceptionHandler.
    @Transactional
    public AuthResponseDto register(RegisterRequestDto request) {

        if (userRepository.existsByUsername(request.username())) {
            throw new UsernameAlreadyTakenException(request.username());
        }

        if (userRepository.existsByEmail(request.email())) {
            throw new EmailAlreadyRegisteredException(request.email());
        }

        User user = new User(
                request.username(),
                passwordEncoder.encode(request.password()),
                request.email(),
                Role.USER);

        User savedUser = userRepository.save(user);

        // Generate rea JWT for the newly registered user
        String token = jwtService.generateToken(savedUser);

        return generateAuthResponse(token, savedUser.getUsername(), savedUser.getEmail(), savedUser.getRole());
    }

    public AuthResponseDto login(LoginRequestDto request) {
        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(request.username(), request.password()));

        User user = (User) authentication.getPrincipal();

        // Generate rea JWT for the authenticated user
        String token = jwtService.generateToken(user);

        return generateAuthResponse(token, user.getUsername(), user.getEmail(), user.getRole());
    }

    private AuthResponseDto generateAuthResponse(String token, String username, String email, Role role) {
        return new AuthResponseDto(
                token,
                username,
                email,
                role.name());
    }

}
