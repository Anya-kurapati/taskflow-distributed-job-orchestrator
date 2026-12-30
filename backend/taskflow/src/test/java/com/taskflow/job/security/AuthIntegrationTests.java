package com.taskflow.job.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.taskflow.job.security.RefreshTokenRepository;
import com.taskflow.job.user.UserRepository;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestExecutionListeners;
import org.springframework.test.context.support.DependencyInjectionTestExecutionListener;
import org.springframework.test.context.support.DirtiesContextTestExecutionListener;
import org.springframework.test.context.web.ServletTestExecutionListener;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestExecutionListeners(listeners = {
        ServletTestExecutionListener.class,
        DependencyInjectionTestExecutionListener.class,
        DirtiesContextTestExecutionListener.class
}, mergeMode = TestExecutionListeners.MergeMode.REPLACE_DEFAULTS)
class AuthIntegrationTests {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository users;
    @Autowired private RefreshTokenRepository refreshTokens;

    @BeforeEach
    void clearIdentityData() {
        refreshTokens.deleteAllInBatch();
        users.deleteAllInBatch();
    }

    @Test
    void registrationIssuesRoleBoundAccessTokenAndHttpOnlyCookies() throws Exception {
        var csrf = fetchCsrfToken();
        var registration = mockMvc.perform(post("/api/v1/auth/register")
                        .cookie(csrf.cookie())
                        .header("X-XSRF-TOKEN", csrf.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"TaskFlow Operator","email":"operator@example.com","password":"a-long-password-123"}
                                """))
                .andExpect(status().isCreated())
                .andReturn();

        var body = objectMapper.readTree(registration.getResponse().getContentAsString());
        var accessToken = body.path("accessToken").asText();
        var refreshCookie = registration.getResponse().getCookie("TASKFLOW_REFRESH");
        var accessCookie = registration.getResponse().getCookie("TASKFLOW_ACCESS");
        assertThat(accessToken).isNotBlank();
        assertThat(body.path("user").path("role").asText()).isEqualTo("OPERATOR");
        assertThat(refreshCookie).isNotNull();
        assertThat(refreshCookie.isHttpOnly()).isTrue();
        assertThat(refreshCookie.getValue()).isNotBlank();
        assertThat(accessCookie).isNotNull();
        assertThat(accessCookie.isHttpOnly()).isTrue();
        assertThat(accessCookie.getPath()).isEqualTo("/api/v1");
        assertThat(refreshTokens.findAll()).hasSize(1);
        assertThat(refreshTokens.findAll().getFirst().getTokenHash()).doesNotContain(refreshCookie.getValue());

        var currentUser = mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(objectMapper.readTree(currentUser.getResponse().getContentAsString()).path("email").asText())
                .isEqualTo("operator@example.com");

        mockMvc.perform(get("/api/v1/dashboard/summary").cookie(accessCookie))
                .andExpect(status().isOk());
    }

    @Test
    void refreshRotationRejectsReusedTokenAndRevokesItsFamily() throws Exception {
        var csrf = fetchCsrfToken();
        var registration = mockMvc.perform(post("/api/v1/auth/register")
                        .cookie(csrf.cookie())
                        .header("X-XSRF-TOKEN", csrf.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Rotation Test","email":"rotation@example.com","password":"another-long-password-123"}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        var originalCookie = registration.getResponse().getCookie("TASKFLOW_REFRESH");

        var rotated = mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(csrf.cookie(), originalCookie)
                        .header("X-XSRF-TOKEN", csrf.token()))
                .andExpect(status().isOk())
                .andReturn();
        var replacementCookie = rotated.getResponse().getCookie("TASKFLOW_REFRESH");
        assertThat(replacementCookie).isNotNull();
        assertThat(replacementCookie.getValue()).isNotEqualTo(originalCookie.getValue());

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(csrf.cookie(), originalCookie)
                        .header("X-XSRF-TOKEN", csrf.token()))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(csrf.cookie(), replacementCookie)
                        .header("X-XSRF-TOKEN", csrf.token()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void unsafeAuthRequestRequiresDoubleSubmitCsrfToken() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());
    }

    private CsrfPair fetchCsrfToken() throws Exception {
        var response = mockMvc.perform(get("/api/v1/auth/csrf"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse();
        var token = objectMapper.readTree(response.getContentAsString()).path("token").asText();
        var cookie = response.getCookie("XSRF-TOKEN");
        assertThat(cookie).isNotNull();
        assertThat(token).isNotBlank();
        return new CsrfPair(token, new Cookie(cookie.getName(), cookie.getValue()));
    }

    private record CsrfPair(String token, Cookie cookie) {
    }
}
