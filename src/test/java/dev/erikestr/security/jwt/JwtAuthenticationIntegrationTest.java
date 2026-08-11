package dev.erikestr.security.jwt;

import java.util.Date;

import javax.crypto.SecretKey;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import dev.erikestr.security.config.TestcontainersConfiguration;
import dev.erikestr.security.security.user.model.Role;
import dev.erikestr.security.security.user.model.User;
import dev.erikestr.security.security.user.repository.UserRepository;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Exercises the REAL JwtService + JwtAuthenticationFilter together — no
 * @MockitoBean JwtService. StudentControllerTest slices around JwtService, so
 * it never touches Jwts.parser().parseSignedClaims(), which is exactly where
 * expired/malformed/wrong-secret tokens throw. This class hits that code path
 * directly, through the live filter chain.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class JwtAuthenticationIntegrationTest {

        @Autowired
        private MockMvc mockMvc;

        @Autowired
        private JwtService jwtService;

        @Autowired
        private UserRepository userRepository;

        @Autowired
        private PasswordEncoder passwordEncoder;

        @Value("${app.jwt.secret}")
        private String configuredSecret;

        // ⛔ Security / Token Validation Tests
        @Test
        void whenNoAuthorizationHeader_thenReturns401() throws Exception {

                mockMvc.perform(get("/api/v1/students"))
                                .andExpect(status().isUnauthorized());
        }

        @Test
        void whenExpiredToken_thenReturns401() throws Exception {

                String expiredToken = Jwts.builder()
                                .subject("someuser")
                                .issuedAt(new Date(System.currentTimeMillis() - 10_000))
                                .expiration(new Date(System.currentTimeMillis() - 5_000)) // already in the past
                                .signWith(signingKey())
                                .compact();

                mockMvc.perform(get("/api/v1/students")
                                .header("Authorization", "Bearer " + expiredToken))
                                .andExpect(status().isUnauthorized());
        }

        @Test
        void whenMalformedToken_thenReturns401() throws Exception {

                mockMvc.perform(get("/api/v1/students")
                                .header("Authorization", "Bearer invalid"))
                                .andExpect(status().isUnauthorized());
        }

        @Test
        void whenTokenSignedWithWrongSecret_thenReturns401() throws Exception {

                // A different, still-valid HS256 key: proves signature verification
                // is what rejects this, not expiry or shape.
                SecretKey wrongKey = Jwts.SIG.HS256.key().build();

                String tokenSignedElsewhere = Jwts.builder()
                                .subject("someuser")
                                .issuedAt(new Date())
                                .expiration(new Date(System.currentTimeMillis() + 60_000))
                                .signWith(wrongKey)
                                .compact();

                mockMvc.perform(get("/api/v1/students")
                                .header("Authorization", "Bearer " + tokenSignedElsewhere))
                                .andExpect(status().isUnauthorized());
        }

        @Test
        void whenValidToken_thenReturns200() throws Exception {

                User admin = userRepository.save(new User(
                                "jwt-it-admin",
                                passwordEncoder.encode("irrelevant-for-this-test"),
                                "jwt-it-admin@example.com",
                                Role.ADMIN));

                String token = jwtService.generateToken(admin);

                mockMvc.perform(get("/api/v1/students")
                                .header("Authorization", "Bearer " + token))
                                .andExpect(status().isOk());
        }

        private SecretKey signingKey() {
                return Keys.hmacShaKeyFor(Decoders.BASE64.decode(configuredSecret));
        }
}
