package dev.erikestr.security.jwt;

import java.io.IOException;

import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(JwtAuthenticationFilter.class);

    private final JwtService jwtService;
    private final UserDetailsService userDetailsService;

    public JwtAuthenticationFilter(JwtService jwtService, UserDetailsService userDetailsService) {
        this.jwtService = jwtService;
        this.userDetailsService = userDetailsService;
    }

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain)
            throws ServletException, IOException {

        // 1. Extract the Authorization header
        final String authHeader = request.getHeader("Authorization");

        // 2. Guard clause: If there is no header, or it doesn't start with "Bearer ", stop proecssing
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {

            // Pass to the next filter
            filterChain.doFilter(request, response);
            return;
        }

        // 3. Extract the actual token (skip the "Bearer " prefix)
        final String jwt = authHeader.substring(7);

        // 4. Extract the username from the token
        String username = null;
        try {
            username = jwtService.extractUsername(jwt);
        } catch (JwtException e) {
            // Expired, malformed, or wrong-signature token: treat exactly like "no token" and
            // let the request fall through unauthenticated. Never let this escape the filter —
            // ExceptionTranslationFilter runs after us in the chain, so a thrown exception here
            // would bypass CustomAuthenticationEntryPoint entirely and surface as a raw 500.
            log.debug("Rejected JWT: {}", e.getMessage());
        }

        // 5. If we found a username AND the user isn't already authenticated in this request context
        if (username != null && SecurityContextHolder.getContext().getAuthentication() == null) {

            // 6. Fetch the user from the database
            UserDetails userDetails = this.userDetailsService.loadUserByUsername(username);

            // 7. Validate the token against the user details and check expiration
            boolean isTokenValid = false;
            try {
                isTokenValid = jwtService.isTokenValid(jwt, userDetails);
            } catch (JwtException e) {
                log.debug("Rejected JWT: {}", e.getMessage());
            }
            if (isTokenValid) {

                // 8. Create the authentication token that Spring Security undestands
                UsernamePasswordAuthenticationToken authToken = new UsernamePasswordAuthenticationToken(
                        userDetails,
                        null,
                        userDetails.getAuthorities());

                // 9. Enforce details about the request (e.g., remote IP address, session ID)
                authToken.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));

                // 10. Finally, update the Security Context
                SecurityContextHolder.getContext().setAuthentication(authToken);
            }
        }

        // 11. Continue the fiter chain so the request can reach your controllers
        filterChain.doFilter(request, response);
    }

}
