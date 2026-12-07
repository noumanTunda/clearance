package com.tundalabs.clearance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.tundalabs.clearance.domain.ClearanceRequest;
import com.tundalabs.clearance.domain.ClearanceStatus;
import com.tundalabs.clearance.exception.ComponentIntegrationException;
import com.tundalabs.clearance.integration.ObjectStorageAdapter;
import com.tundalabs.clearance.repository.ClearanceRequestRepository;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ClearanceIntegrationTest {

    private static final String REQUESTS_PATH = "/api/v1/clearances";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ClearanceRequestRepository repository;

    @Autowired
    private JwtAuthenticationConverter jwtAuthenticationConverter;

    @MockitoBean
    private ObjectStorageAdapter objectStorageAdapter;

    @BeforeEach
    void setUp() {
        repository.deleteAll();
        reset(objectStorageAdapter);
    }

    @Test
    void approveRequestGeneratesPdfStoresItAndExposesPublicVerification() throws Exception {
        long requestId = submitPendingRequest();

        MvcResult approval = mockMvc.perform(patch(REQUESTS_PATH + "/" + requestId + "/review")
                        .with(approver())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "decision": "APPROVED",
                                  "approverRemarks": "Documents verified"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.approvedBy").value("admin1"))
                .andExpect(jsonPath("$.verificationCode").isNotEmpty())
                .andReturn();

        String verificationCode =
                JsonPath.read(approval.getResponse().getContentAsString(), "$.verificationCode");

        ArgumentCaptor<String> keyCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<byte[]> pdfCaptor = ArgumentCaptor.forClass(byte[].class);
        verify(objectStorageAdapter).upload(keyCaptor.capture(), pdfCaptor.capture());

        assertThat(keyCaptor.getValue()).matches("certificates/\\d{4}/" + requestId + "\\.pdf");
        byte[] pdf = pdfCaptor.getValue();
        assertThat(new String(pdf, 0, Math.min(pdf.length, 5), StandardCharsets.US_ASCII))
                .isEqualTo("%PDF-");

        ClearanceRequest stored = repository.findById(requestId).orElseThrow();
        assertThat(stored.getStatus()).isEqualTo(ClearanceStatus.APPROVED);
        assertThat(stored.getApprovedAt()).isNotNull();
        assertThat(stored.getCertificateObjectKey()).isEqualTo(keyCaptor.getValue());

        mockMvc.perform(get(REQUESTS_PATH + "/verify/" + verificationCode))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("VALID"))
                .andExpect(jsonPath("$.applicantFullName").value("Ada Student"))
                .andExpect(jsonPath("$.organizationUnit").value("Department of Engineering"))
                .andExpect(jsonPath("$.approverUsername").value("admin1"));

        when(objectStorageAdapter.download(anyString()))
                .thenReturn(new ByteArrayInputStream(pdf));

        mockMvc.perform(get(REQUESTS_PATH + "/" + requestId + "/download").with(applicant()))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(content().bytes(pdf));
    }

    @Test
    void invalidInputReturnsBadRequestAndProcessedRequestIsImmutable() throws Exception {
        mockMvc.perform(post(REQUESTS_PATH)
                        .with(applicant())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "applicantFullName": " ",
                                  "organizationUnit": "",
                                  "purpose": ""
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.path").value(REQUESTS_PATH));

        long requestId = submitPendingRequest();
        String approvalBody = """
                {
                  "decision": "APPROVED",
                  "approverRemarks": "Approved once"
                }
                """;

        mockMvc.perform(patch(REQUESTS_PATH + "/" + requestId + "/review")
                        .with(approver())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(approvalBody))
                .andExpect(status().isOk());

        mockMvc.perform(patch(REQUESTS_PATH + "/" + requestId + "/review")
                        .with(approver())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(approvalBody))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("BUSINESS_RULE_VIOLATION"));

        verify(objectStorageAdapter, times(1)).upload(anyString(), any(byte[].class));
    }

    @Test
    void minioFailureReturnsServiceUnavailableAndRollsBackToPending() throws Exception {
        long requestId = submitPendingRequest();
        doThrow(new ComponentIntegrationException(
                        "MINIO_STORAGE", "Simulated MinIO outage.", new RuntimeException("connection refused")))
                .when(objectStorageAdapter)
                .upload(anyString(), any(byte[].class));

        mockMvc.perform(patch(REQUESTS_PATH + "/" + requestId + "/review")
                        .with(approver())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "decision": "APPROVED",
                                  "approverRemarks": "Attempted approval"
                                }
                                """))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.errorCode").value("COMPONENT_UNAVAILABLE"))
                .andExpect(jsonPath("$.failedComponent").value("MINIO_STORAGE"));

        ClearanceRequest stored = repository.findById(requestId).orElseThrow();
        assertThat(stored.getStatus()).isEqualTo(ClearanceStatus.PENDING);
        assertThat(stored.getVerificationCode()).isNull();
        assertThat(stored.getCertificateObjectKey()).isNull();
        assertThat(stored.getApprovedAt()).isNull();
        assertThat(stored.getReviewedBy()).isNull();
    }

    @Test
    void securityAndNotFoundErrorsUseStructuredResponses() throws Exception {
        String validBody = """
                {
                  "applicantFullName": "Ada Student",
                  "organizationUnit": "Department of Engineering",
                  "purpose": "Graduation clearance"
                }
                """;

        mockMvc.perform(post(REQUESTS_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"));

        mockMvc.perform(post(REQUESTS_PATH)
                        .with(approver())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.errorCode").value("FORBIDDEN"));

        mockMvc.perform(get(REQUESTS_PATH + "/verify/00000000-0000-0000-0000-000000000000"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.errorCode").value("NOT_FOUND"));

        mockMvc.perform(get(REQUESTS_PATH + "/missing").with(applicant()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("NOT_FOUND"));

        mockMvc.perform(patch(REQUESTS_PATH + "/not-a-number/review")
                        .with(approver())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"APPROVED\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("INVALID_PARAMETER"));
    }

    @Test
    void jwtConverterExtractsRealmRolesAndPreferredUsername() {
        Jwt jwt = Jwt.withTokenValue("test-token")
                .header("alg", "none")
                .subject("subject-id")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60))
                .claim("preferred_username", "student1")
                .claim("realm_access", Map.of("roles", List.of("APPLICANT")))
                .build();

        var authentication = jwtAuthenticationConverter.convert(jwt);

        assertThat(authentication).isNotNull();
        assertThat(authentication.getName()).isEqualTo("student1");
        assertThat(authentication.getAuthorities())
                .extracting(GrantedAuthority::getAuthority)
                .contains("ROLE_APPLICANT");
    }

    @Test
    void openApiAndSwaggerUiArePubliclyAvailable() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info.title").value("Clearance Core Service API"))
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.type").value("http"))
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"));

        mockMvc.perform(get("/swagger-ui/index.html"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML));

        mockMvc.perform(get("/swagger-ui.html"))
                .andExpect(status().is3xxRedirection());
    }

    private long submitPendingRequest() throws Exception {
        MvcResult result = mockMvc.perform(post(REQUESTS_PATH)
                        .with(applicant())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "applicantFullName": "Ada Student",
                                  "organizationUnit": "Department of Engineering",
                                  "purpose": "Graduation clearance"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn();
        Number id = JsonPath.read(result.getResponse().getContentAsString(), "$.id");
        return id.longValue();
    }

    private RequestPostProcessor applicant() {
        return jwt()
                .jwt(builder -> builder
                        .subject("student1")
                        .claim("preferred_username", "student1")
                        .claim("realm_access", Map.of("roles", List.of("APPLICANT"))))
                .authorities(new SimpleGrantedAuthority("ROLE_APPLICANT"));
    }

    private RequestPostProcessor approver() {
        return jwt()
                .jwt(builder -> builder
                        .subject("admin1")
                        .claim("preferred_username", "admin1")
                        .claim("realm_access", Map.of("roles", List.of("APPROVER"))))
                .authorities(new SimpleGrantedAuthority("ROLE_APPROVER"));
    }
}
