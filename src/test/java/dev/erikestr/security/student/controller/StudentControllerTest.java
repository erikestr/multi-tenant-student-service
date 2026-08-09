package dev.erikestr.security.student.controller;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;

import dev.erikestr.security.jwt.JwtService;
import dev.erikestr.security.security.config.SecurityConfig;
import dev.erikestr.security.security.handler.CustomAccessDeniedHandler;
import dev.erikestr.security.security.handler.CustomAuthenticationEntryPoint;
import dev.erikestr.security.student.dto.StudentRequestDto;
import dev.erikestr.security.student.dto.StudentResponseDto;
import dev.erikestr.security.student.service.StudentService;
import org.springframework.security.core.userdetails.UserDetails;

import static org.hamcrest.Matchers.endsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import java.util.List;

@WebMvcTest(controllers = StudentController.class)
@Import({ SecurityConfig.class, CustomAuthenticationEntryPoint.class, CustomAccessDeniedHandler.class })
public class StudentControllerTest {

    @Autowired
    private MockMvc mockMvc;

    // Create ObjectMapper directly to bypass container injection issues, using Jackson 3
    private final ObjectMapper objectMapper = JsonMapper.builder().build();

    @MockitoBean
    private AuthenticationProvider authenticationProvider;
    @MockitoBean
    private JwtService jwtService;
    @MockitoBean
    private UserDetailsService userDetailsService;
    @MockitoBean
    private StudentService studentService;

    // ⛔ Security / Token Validation Tests
    @Test
    void whenNoAuthorizationHeader_thenReturns401() throws Exception {

        mockMvc.perform(get("/api/v1/students"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void whenMalformedOrExpiredToken_thenReturns401() throws Exception {

        // Username resolves but the token itself fails validation (e.g. expired/tampered),
        // so JwtAuthenticationFilter never populates the SecurityContext and the request
        // reaches the authorization filter as unauthenticated.
        UserDetails mockUserDetails = org.mockito.Mockito.mock(UserDetails.class);

        Mockito.when(jwtService.extractUsername("bad-token"))
                .thenReturn("someuser");

        Mockito.when(userDetailsService.loadUserByUsername(ArgumentMatchers.any()))
                .thenReturn(mockUserDetails);

        Mockito.when(jwtService.isTokenValid("bad-token", mockUserDetails))
                .thenReturn(false);

        mockMvc.perform(get("/api/v1/students")
                .header("Authorization", "Bearer: bad-token"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "USER") // Simulating a logged-in user with ROLE_USER trying to hit an ADMIN endpoint
    void whenValidTokenInsufficientRole_thenReturns403() throws Exception {

        mockMvc.perform(get("/api/v1/students"))
                .andExpect(status().isForbidden());
    }

    // 🔐 Authorization Tests
    @Test
    @WithMockUser(roles = "ADMIN") // Simulates an authenticated user with ROLE_ADMIN
    void whenGetStudentsWithAdminRole_thenReturns200AndPage() throws Exception {

        // 1. Arrange (Mock the Service)
        StudentResponseDto dummyStudent = new StudentResponseDto(1L, "Jonh", 99);
        Page<StudentResponseDto> dummyPage = new PageImpl<StudentResponseDto>(List.of(dummyStudent));

        Mockito.when(studentService.getAllStudents(ArgumentMatchers.any(Pageable.class)))
                .thenReturn(dummyPage);

        // 2. Act & Assert
        mockMvc.perform(get("/api/v1/students"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].name").value("Jonh"))
                .andExpect(jsonPath("$.content[0].marks").value(99));
    }

    @Test
    @WithMockUser(roles = "ADMIN") // Simulates an authenticated user with ROLE_ADMIN
    void whenGetStudentById_thenReturn200AndStudent() throws Exception {

        // 1. Arrange (Mock the Service)
        Long studentId = 1L;
        StudentResponseDto dummyStudent = new StudentResponseDto(studentId, "Jonh", 99);

        Mockito.when(studentService.getStudentById(studentId))
                .thenReturn(dummyStudent);

        // 2. Act & Assert
        mockMvc.perform(get("/api/v1/students/{id}", studentId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(studentId))
                .andExpect(jsonPath("$.name").value("Jonh"))
                .andExpect(jsonPath("$.marks").value(99));
    }

    @Test
    @WithMockUser(roles = "ADMIN") // Simulates an authenticated user with ROLE_ADMIN
    void whenCreateStudent_thenReturns201() throws Exception {

        // 1. Arrange (Mock the Service)
        StudentRequestDto dummyRequestDto = new StudentRequestDto("Jonh", 99);
        StudentResponseDto dummyResponseDto = new StudentResponseDto(3L, "Jonh", 99);

        // Use any() because the controller creates a new instance of the DTO during JSON deserialization
        Mockito.when(studentService.createStudent(ArgumentMatchers.any(StudentRequestDto.class)))
                .thenReturn(dummyResponseDto);

        // 2. Act & Assert
        mockMvc.perform(post("/api/v1/students")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dummyRequestDto))) // Convert DTO to JSON
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", endsWith("/api/v1/students/3")))
                .andExpect(jsonPath("$.id").value(3L))
                .andExpect(jsonPath("$.name").value("Jonh"))
                .andExpect(jsonPath("$.marks").value(99));
    }
}
