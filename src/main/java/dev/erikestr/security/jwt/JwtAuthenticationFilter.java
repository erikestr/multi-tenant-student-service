package dev.erikestr.security.jwt;

import java.io.IOException;

import org.jspecify.annotations.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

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
        final String username = jwtService.extractUsername(jwt);

        // 5. If we found a username AND the user isn't already authenticated in this request context
        if (username != null && SecurityContextHolder.getContext().getAuthentication() == null) {

            // 6. Fetch the user from the database
            UserDetails userDetails = this.userDetailsService.loadUserByUsername(username);

            // 7. Validate the token against the user details and check expiration
            if (jwtService.isTokenValid(jwt, userDetails)) {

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
