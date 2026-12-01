package com.projeto.ticket_wave;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.projeto.ticket_wave.modules.events.application.port.EventImageRepository;
import com.projeto.ticket_wave.modules.events.infrastructure.persistence.CategoryJpaRepository;
import com.projeto.ticket_wave.modules.events.infrastructure.persistence.VenueJpaRepository;
import com.projeto.ticket_wave.modules.events.infrastructure.persistence.entity.AddressJpaEntity;
import com.projeto.ticket_wave.modules.events.infrastructure.persistence.entity.CategoryJpaEntity;
import com.projeto.ticket_wave.modules.events.infrastructure.persistence.entity.EventImageJpaEntity;
import com.projeto.ticket_wave.modules.events.infrastructure.persistence.entity.EventJpaEntity;
import com.projeto.ticket_wave.modules.events.infrastructure.persistence.entity.VenueJpaEntity;
import com.projeto.ticket_wave.modules.identity.application.port.UserRepository;
import com.projeto.ticket_wave.modules.identity.domain.entity.User;
import com.projeto.ticket_wave.modules.identity.domain.enums.Role;
import com.projeto.ticket_wave.modules.identity.infrastructure.security.CustomUserDetails;
import com.projeto.ticket_wave.modules.identity.infrastructure.security.JwtService;
import com.projeto.ticket_wave.modules.identity.infrastructure.security.GoogleIdentityVerifier;
import com.projeto.ticket_wave.modules.organizations.domain.OrganizationFinancialStatus;
import com.projeto.ticket_wave.modules.organizations.domain.OrganizationMemberRole;
import com.projeto.ticket_wave.modules.organizations.domain.OrganizationType;
import com.projeto.ticket_wave.modules.organizations.domain.VerificationStatus;
import com.projeto.ticket_wave.modules.organizations.infrastructure.persistence.VerificationHistoryJpaEntity;
import com.projeto.ticket_wave.modules.organizations.infrastructure.persistence.VerificationHistoryJpaRepository;
import com.projeto.ticket_wave.modules.organizations.infrastructure.persistence.OrganizationJpaEntity;
import com.projeto.ticket_wave.modules.organizations.infrastructure.persistence.OrganizationJpaRepository;
import com.projeto.ticket_wave.modules.organizations.infrastructure.persistence.OrganizationMemberJpaEntity;
import com.projeto.ticket_wave.modules.organizations.infrastructure.persistence.OrganizationMemberJpaRepository;
import com.projeto.ticket_wave.modules.payments.StripeGateway;
import com.projeto.ticket_wave.modules.ticketing.domain.enums.PaymentMethod;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.util.HexFormat;
import jakarta.persistence.EntityManager;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.RequestDispatcher;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class ApiErrorTests {
    @Autowired
    private MockMvc mvc;

    @Autowired
    private UserRepository users;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private ObjectMapper json;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private TransactionTemplate transactions;

    @MockitoBean
    private StripeGateway stripe;

    @MockitoBean
    private JavaMailSender mail;

    @MockitoBean
    private GoogleIdentityVerifier google;

    @Autowired
    private org.springframework.security.crypto.password.PasswordEncoder passwords;

    @Autowired
    private CategoryJpaRepository categories;

    @Autowired
    private VenueJpaRepository venues;

    @Autowired
    private EventImageRepository eventImages;

    @Autowired
    private OrganizationJpaRepository organizations;

    @Autowired
    private VerificationHistoryJpaRepository verificationHistory;

    @MockitoSpyBean
    private OrganizationMemberJpaRepository organizationMembers;

    @DynamicPropertySource
    static void organizationDocumentKey(DynamicPropertyRegistry registry) {
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        String encodedKey = Base64.getEncoder().encodeToString(key);
        registry.add("app.organizations.document-key", () -> encodedKey);
        registry.add("app.stripe.checkout-webhook-secret", () -> "whsec_checkout_fixture");
        registry.add("app.stripe.connect-webhook-secret", () -> "whsec_connect_fixture");
    }

    @Test
    void registersLogsInRotatesAndRevokesTokens() throws Exception {
        String auth = "/v1/api/auth";
        String protectedPath = auth + "/me";
        expectError(mvc.perform(get(protectedPath)), 401, protectedPath);
        expectError(mvc.perform(get(protectedPath).header(HttpHeaders.AUTHORIZATION, "Bearer invalid-token")),
                401, protectedPath).andExpect(jsonPath("$.message").value("Token inválido"));
        mvc.perform(post(auth + "/register").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name":"JWT Test","email":"jwt-flow@example.test","password":"test-password","phone":"11944445555",
                         "birthDate":"1995-04-20","cpf":"529.982.247-25","passwordConfirmation":"test-password",
                         "address":{"zipCode":"01001-000","street":"Praça da Sé","number":"S/N","district":"Sé","city":"São Paulo","state":"SP"}}
                        """))
                .andExpect(status().isOk());

        User registered = users.findByEmail("jwt-flow@example.test").orElseThrow();
        assertThat(registered.getBirthDate()).isEqualTo(LocalDate.of(1995, 4, 20));
        assertThat(registered.getCpf()).isEqualTo("52998224725");
        assertThat(registered.getRegistrationAddress().zipCode()).isEqualTo("01001000");
        assertThat(registered.getRegistrationAddress().street()).isEqualTo("Praça da Sé");
        assertThat(registered.getRegistrationAddress().number()).isEqualTo("S/N");

        String login = """
                {"email":"jwt-flow@example.test","password":"test-password"}
                """;
        expectError(mvc.perform(post(auth + "/login").contentType(MediaType.APPLICATION_JSON)
                .content(login.replace("test-password", "wrong-password"))), 401, auth + "/login");
        String loginBody = mvc.perform(post(auth + "/login").contentType(MediaType.APPLICATION_JSON).content(login))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.refreshToken").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        var session = json.readTree(loginBody);
        mvc.perform(get(protectedPath).header(HttpHeaders.AUTHORIZATION, "Bearer " + session.get("accessToken").asText()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("jwt-flow@example.test"));

        String oldRefresh = json.createObjectNode().put("refreshToken", session.get("refreshToken").asText()).toString();
        String refreshedBody = mvc.perform(post(auth + "/refresh")
                .contentType(MediaType.APPLICATION_JSON).content(oldRefresh))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.refreshToken").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        var refreshed = json.readTree(refreshedBody);
        mvc.perform(get(protectedPath).header(HttpHeaders.AUTHORIZATION, "Bearer " + refreshed.get("accessToken").asText()))
                .andExpect(status().isOk());
        expectError(mvc.perform(post(auth + "/refresh").contentType(MediaType.APPLICATION_JSON).content(oldRefresh)),
                401, auth + "/refresh");

        String currentRefresh = json.createObjectNode().put("refreshToken", refreshed.get("refreshToken").asText()).toString();
        mvc.perform(post(auth + "/logout").contentType(MediaType.APPLICATION_JSON).content(currentRefresh))
                .andExpect(status().isOk());
        expectError(mvc.perform(post(auth + "/refresh").contentType(MediaType.APPLICATION_JSON).content(currentRefresh)),
                401, auth + "/refresh");
    }

    @Test
    void formatsValidationAndMalformedRequests() throws Exception {
        String path = "/v1/api/auth/register";
        expectError(mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content("{}")), 400, path)
                .andExpect(jsonPath("$.violations.length()").value(8));
        expectError(mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content("{")), 400, path)
                .andExpect(jsonPath("$.violations").isEmpty());
        expectError(mvc.perform(post(path).contentType(MediaType.TEXT_PLAIN).content("{}")), 415, path);
        expectError(mvc.perform(get(path)), 405, path)
                .andExpect(header().string(HttpHeaders.ALLOW, "POST"));
    }

    @Test
    void formatsAuthenticationFailures() throws Exception {
        String path = "/v1/api/auth/refresh";
        expectError(mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON)
                .content("{\"refreshToken\":\"unknown-token\"}")), 401, path);
        expectError(mvc.perform(get("/users/me")), 401, "/users/me");
    }

    @Test
    void formatsDuplicateRegistration() throws Exception {
        String path = "/v1/api/auth/register";
        String registration = """
                {"name":"Nova conta","email":"duplicate@example.test","password":"test-password","phone":"11933334444",
                 "birthDate":"1995-04-20","cpf":"111.444.777-35","passwordConfirmation":"test-password",
                         "address":{"zipCode":"01001-000","street":"Praça da Sé","number":"S/N","district":"Sé","city":"São Paulo","state":"SP"}}
                """;
        expectError(mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON)
                .content(registration.replace("111.444.777-35", "111.111.111-11"))), 400, path)
                .andExpect(jsonPath("$.violations[0].field").value("cpf"));
        expectError(mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON)
                .content(registration.replace("01001-000", "123"))), 400, path)
                .andExpect(jsonPath("$.violations[0].field").value("address.zipCode"));
        expectError(mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON)
                .content(registration.replace("1995-04-20", "2099-01-01"))), 400, path)
                .andExpect(jsonPath("$.violations[0].field").value("birthDate"));
        expectError(mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON)
                .content(registration.replace("\"passwordConfirmation\":\"test-password\"", "\"passwordConfirmation\":\"wrong-password\""))),
                400, path).andExpect(jsonPath("$.violations[0].message").value("As senhas devem ser iguais."));
        mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(registration))
                .andExpect(status().isOk());
        expectError(mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(registration)), 409, path);
        expectError(mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON)
                .content(registration.replace("duplicate@example.test", "another@example.test")
                        .replace("111.444.777-35", "12345678909"))), 409, path);
        expectError(mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON)
                .content(registration.replace("duplicate@example.test", "another@example.test")
                        .replace("11933334444", "11933336666").replace("111.444.777-35", "11144477735"))), 409, path);
    }

    @Test
    void formatsContainerErrorsWithoutExposingExceptionDetails() throws Exception {
        String originalPath = "/v1/api/event";
        expectError(mvc.perform(get("/error").with(request -> {
            request.setDispatcherType(DispatcherType.ERROR);
            return request;
        }).requestAttr(RequestDispatcher.ERROR_STATUS_CODE, 500)
                .requestAttr(RequestDispatcher.ERROR_REQUEST_URI, originalPath)
                .requestAttr(RequestDispatcher.ERROR_MESSAGE, "Internal exception details")),
                500, originalPath)
                .andExpect(jsonPath("$.message").value("Ocorreu um erro interno. Tente novamente mais tarde."));
    }

    @Test
    @Transactional
    void formatsAuthorizationLookupAndEventValidation() throws Exception {
        User user = new User();
        user.setName("Test user");
        user.setEmail("api-errors@example.test");
        user.setPassword("test-hash");
        user.setPhone("11911112222");
        user.setRole(Role.ROLE_CUSTOMER);
        user = users.save(user);
        String customerToken = "Bearer " + jwtService.generateToken(new CustomUserDetails(user));

        String eventPath = "/v1/api/event";
        String missingUser = "/users/" + UUID.randomUUID();
        expectError(mvc.perform(get(missingUser).header(HttpHeaders.AUTHORIZATION, customerToken)), 404, missingUser);
        expectError(mvc.perform(get("/users/invalid-id").header(HttpHeaders.AUTHORIZATION, customerToken)), 400, "/users/invalid-id");
        expectError(mvc.perform(get("/nonexistent").header(HttpHeaders.AUTHORIZATION, customerToken)), 404, "/nonexistent");

        String event = """
                {
                  "title": "Evento de teste",
                  "shortDescription": "Descrição curta",
                  "description": "Descrição do evento",
                  "startDate": "2099-01-01T10:00:00",
                  "endDate": "2099-01-01T11:00:00",
                  "capacity": 100,
                  "ticketPrice": 50.00,
                  "eventType": "ONLINE",
                  "categoryId": "00000000-0000-0000-0000-000000000001",
                  "venueId": "00000000-0000-0000-0000-000000000002"
                }
                """;
        expectError(mvc.perform(post(eventPath).header(HttpHeaders.AUTHORIZATION, customerToken)
                .contentType(MediaType.APPLICATION_JSON).content(event)), 403, eventPath);

        expectError(mvc.perform(post(eventPath).contentType(MediaType.APPLICATION_JSON).content(event)), 401, eventPath);

        String adminToken = bearerFor("admin-role@example.test", "11999991111", Role.ROLE_ADMIN);
        expectError(mvc.perform(post(eventPath).header(HttpHeaders.AUTHORIZATION, adminToken)
                .contentType(MediaType.APPLICATION_JSON).content(event)), 403, eventPath);

        user.setRole(Role.ROLE_ORGANIZER);
        User organizer = users.save(user);
        String organizerToken = "Bearer " + jwtService.generateToken(new CustomUserDetails(organizer));
        expectError(mvc.perform(post(eventPath).header(HttpHeaders.AUTHORIZATION, organizerToken)
                .contentType(MediaType.APPLICATION_JSON).content(event.replace("\"capacity\": 100", "\"capacity\": 0"))),
                400, eventPath).andExpect(jsonPath("$.violations[0].field").value("capacity"));

        UUID organizationId = organizationFor(organizer.getId(), "Organização do CRUD");
        String validEvent = json.readValue(eventWithReferences(event, ""), ObjectNode.class)
                .put("organizationId", organizationId.toString()).toString();
        expectError(mvc.perform(post(eventPath).header(HttpHeaders.AUTHORIZATION, organizerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(validEvent.replace("2099-01-01T11:00:00", "2099-01-01T09:00:00"))), 400, eventPath);

        String created = mvc.perform(post(eventPath).header(HttpHeaders.AUTHORIZATION, organizerToken)
                .contentType(MediaType.APPLICATION_JSON).content(validEvent))
                .andExpect(status().isOk()).andExpect(jsonPath("$.eventStatus").value("DRAFT"))
                .andExpect(jsonPath("$.published").value(false)).andReturn().getResponse().getContentAsString();
        String id = json.readTree(created).get("id").asText();
        String itemPath = eventPath + "/" + id;
        String publishPath = itemPath + "/publish";
        String cancelPath = itemPath + "/cancel";
        String minePath = eventPath + "/mine";
        String searchPath = eventPath + "/search";

        String participantToken = bearerFor("participant-role@example.test", "11999992222", Role.ROLE_CUSTOMER);
        String otherOrganizerToken = bearerFor("organizer-role@example.test", "11999993333", Role.ROLE_ORGANIZER);
        expectError(mvc.perform(get(itemPath).header(HttpHeaders.AUTHORIZATION, participantToken)), 404, itemPath);
        expectError(mvc.perform(get(minePath).header(HttpHeaders.AUTHORIZATION, participantToken)), 403, minePath);
        mvc.perform(get(minePath).header(HttpHeaders.AUTHORIZATION, organizerToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content[0].id").value(id));
        expectError(mvc.perform(get(minePath).header(HttpHeaders.AUTHORIZATION, otherOrganizerToken)), 403, minePath);
        mvc.perform(get(searchPath).header(HttpHeaders.AUTHORIZATION, participantToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content").isEmpty());

        expectError(mvc.perform(put(itemPath).contentType(MediaType.APPLICATION_JSON).content("{}")), 401, itemPath);
        expectError(mvc.perform(delete(itemPath)), 401, itemPath);
        expectError(mvc.perform(patch(publishPath)), 401, publishPath);
        expectError(mvc.perform(patch(cancelPath)), 401, cancelPath);
        for (String deniedToken : new String[]{participantToken, adminToken, otherOrganizerToken}) {
            expectError(mvc.perform(put(itemPath).header(HttpHeaders.AUTHORIZATION, deniedToken)
                    .contentType(MediaType.APPLICATION_JSON).content("{}")), 403, itemPath);
            expectError(mvc.perform(delete(itemPath).header(HttpHeaders.AUTHORIZATION, deniedToken)), 403, itemPath);
            expectError(mvc.perform(patch(publishPath).header(HttpHeaders.AUTHORIZATION, deniedToken)), 403, publishPath);
            expectError(mvc.perform(patch(cancelPath).header(HttpHeaders.AUTHORIZATION, deniedToken)), 403, cancelPath);
        }

        expectError(mvc.perform(put(itemPath).header(HttpHeaders.AUTHORIZATION, organizerToken)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"startDate":"2099-01-01T12:00:00"}
                        """)), 400, itemPath);
        LocalDateTime now = LocalDateTime.now();
        entityManager.createQuery("""
                UPDATE Event e SET e.startDate = :start, e.availableTickets = 80 WHERE e.id = :id
                """).setParameter("start", now.minusDays(1)).setParameter("id", UUID.fromString(id)).executeUpdate();
        entityManager.clear();
        expectError(mvc.perform(patch(publishPath).header(HttpHeaders.AUTHORIZATION, organizerToken)), 400, publishPath);
        expectError(mvc.perform(put(itemPath).header(HttpHeaders.AUTHORIZATION, organizerToken)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"capacity":19}
                        """)), 400, itemPath);
        mvc.perform(put(itemPath).header(HttpHeaders.AUTHORIZATION, organizerToken)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"title":"Evento atualizado","startDate":"2099-01-01T10:00:00","capacity":60,"ticketPrice":0}
                        """))
                .andExpect(status().isOk()).andExpect(jsonPath("$.title").value("Evento atualizado"))
                .andExpect(jsonPath("$.availableTickets").value(40));

        mvc.perform(patch(publishPath).header(HttpHeaders.AUTHORIZATION, organizerToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.eventStatus").value("PUBLISHED"))
                .andExpect(jsonPath("$.published").value(true));
        mvc.perform(patch(publishPath).header(HttpHeaders.AUTHORIZATION, organizerToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.published").value(true));
        mvc.perform(get(itemPath).header(HttpHeaders.AUTHORIZATION, participantToken))
                .andExpect(status().isOk());
        mvc.perform(get(searchPath).header(HttpHeaders.AUTHORIZATION, participantToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content[0].id").value(id));
        mvc.perform(get(itemPath).header(HttpHeaders.AUTHORIZATION, participantToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.category").value("Autorização"))
                .andExpect(jsonPath("$.classification").value("SOCIAL"))
                .andExpect(jsonPath("$.networkingFeatures[0]").value("WALL"))
                .andExpect(jsonPath("$.networkingFeatures[1]").value("GROUPS"))
                .andExpect(jsonPath("$.networkingFeatures.length()").value(2));
        expectError(mvc.perform(put(itemPath).header(HttpHeaders.AUTHORIZATION, organizerToken)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"classification":"UNKNOWN"}
                        """)), 400, itemPath);
        mvc.perform(put(itemPath).header(HttpHeaders.AUTHORIZATION, organizerToken)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"classification":"PROFESSIONAL"}
                        """))
                .andExpect(status().isOk()).andExpect(jsonPath("$.eventType").value("ONLINE"))
                .andExpect(jsonPath("$.classification").value("PROFESSIONAL"));
        mvc.perform(get(itemPath).header(HttpHeaders.AUTHORIZATION, participantToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.networkingFeatures[0]").value("MEETING_AGENDA"))
                .andExpect(jsonPath("$.networkingFeatures[1]").value("ROOMS"))
                .andExpect(jsonPath("$.networkingFeatures.length()").value(2));
        mvc.perform(put(itemPath).header(HttpHeaders.AUTHORIZATION, organizerToken)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"networkingEnabled":false}
                        """))
                .andExpect(status().isOk()).andExpect(jsonPath("$.classification").value("PROFESSIONAL"))
                .andExpect(jsonPath("$.networkingFeatures").isEmpty());
        expectError(mvc.perform(delete(itemPath).header(HttpHeaders.AUTHORIZATION, organizerToken)), 409, itemPath);

        mvc.perform(patch(cancelPath).header(HttpHeaders.AUTHORIZATION, organizerToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.eventStatus").value("CANCELLED"))
                .andExpect(jsonPath("$.published").value(false));
        mvc.perform(patch(cancelPath).header(HttpHeaders.AUTHORIZATION, organizerToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.eventStatus").value("CANCELLED"));
        mvc.perform(get(minePath).header(HttpHeaders.AUTHORIZATION, organizerToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content[0].status").value("CANCELLED"));
        mvc.perform(get(searchPath).header(HttpHeaders.AUTHORIZATION, participantToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content").isEmpty());
        expectError(mvc.perform(get(itemPath).header(HttpHeaders.AUTHORIZATION, participantToken)), 404, itemPath);
        expectError(mvc.perform(patch(publishPath).header(HttpHeaders.AUTHORIZATION, organizerToken)), 409, publishPath);
        expectError(mvc.perform(put(itemPath).header(HttpHeaders.AUTHORIZATION, organizerToken)
                .contentType(MediaType.APPLICATION_JSON).content("{}")), 409, itemPath);
        expectError(mvc.perform(delete(itemPath).header(HttpHeaders.AUTHORIZATION, organizerToken)), 409, itemPath);

        String secondDraft = mvc.perform(post(eventPath).header(HttpHeaders.AUTHORIZATION, organizerToken)
                .contentType(MediaType.APPLICATION_JSON).content(json.readValue(validEvent, ObjectNode.class)
                        .put("title", "Rascunho para excluir").put("classification", "PROFESSIONAL").toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.classification").value("PROFESSIONAL"))
                .andReturn().getResponse().getContentAsString();
        String draftPath = eventPath + "/" + json.readTree(secondDraft).get("id").asText();
        mvc.perform(delete(draftPath).header(HttpHeaders.AUTHORIZATION, organizerToken))
                .andExpect(status().isNoContent());
        expectError(mvc.perform(get(draftPath).header(HttpHeaders.AUTHORIZATION, organizerToken)), 404, draftPath);
    }

    @Test
    @Transactional
    void participantCanCreateViewEditAndDeleteTheirOwnProfile() throws Exception {
        String path = "/v1/api/profile/me";
        String owner = bearerFor("profile@example.test", "11999994444", Role.ROLE_CUSTOMER);
        String other = bearerFor("other-profile@example.test", "11999995555", Role.ROLE_CUSTOMER);
        String organizer = bearerFor("profile-organizer@example.test", "11999996666", Role.ROLE_ORGANIZER);

        expectError(mvc.perform(get(path)), 401, path);
        expectError(mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, organizer)), 403, path);
        expectError(mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, owner)), 404, path);
        expectError(mvc.perform(multipart(HttpMethod.PUT, path).header(HttpHeaders.AUTHORIZATION, owner)
                .param("name", " ")), 400, path);
        expectError(mvc.perform(multipart(HttpMethod.PUT, path)
                .file(new MockMultipartFile("photo", "invalid.png", "image/png", new byte[]{1, 2, 3}))
                .header(HttpHeaders.AUTHORIZATION, owner).param("name", "Nome do perfil")), 400, path);

        ByteArrayOutputStream png = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", png);
        String encodedPhoto = Base64.getEncoder().encodeToString(png.toByteArray());
        mvc.perform(multipart(HttpMethod.PUT, path)
                .file(new MockMultipartFile("photo", "profile.png", "image/png", png.toByteArray()))
                .header(HttpHeaders.AUTHORIZATION, owner)
                .param("name", "Nome do perfil").param("occupation", "Designer")
                .param("city", "São Paulo").param("bio", "Acompanho eventos de design."))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.photoType").value("image/png"))
                .andExpect(jsonPath("$.photo").value(encodedPhoto));
        mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.occupation").value("Designer"))
                .andExpect(jsonPath("$.city").value("São Paulo"))
                .andExpect(jsonPath("$.bio").value("Acompanho eventos de design."));
        expectError(mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, other)), 404, path);

        mvc.perform(multipart(HttpMethod.PUT, path).header(HttpHeaders.AUTHORIZATION, owner)
                .param("name", "Nome atualizado"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Nome atualizado"))
                .andExpect(jsonPath("$.photo").value(encodedPhoto));
        mvc.perform(multipart(HttpMethod.PUT, path).header(HttpHeaders.AUTHORIZATION, owner)
                .param("name", "Nome atualizado").param("removePhoto", "true"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.photo").isEmpty());

        mvc.perform(delete(path).header(HttpHeaders.AUTHORIZATION, owner)).andExpect(status().isNoContent());
        expectError(mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, owner)), 404, path);
        mvc.perform(get("/v1/api/auth/me").header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(status().isOk()).andExpect(jsonPath("$.email").value("profile@example.test"));
    }

    @Test
    @Transactional
    void suggestsConnectionsBySharedInterestsAndCompatibleGoals() throws Exception {
        String path = "/v1/api/profile/me";
        String viewer = bearerFor("suggestions@example.test", "11999994101", Role.ROLE_CUSTOMER);
        String bestMatch = bearerFor("best-match@example.test", "11999994102", Role.ROLE_CUSTOMER);
        String goalMatch = bearerFor("goal-match@example.test", "11999994103", Role.ROLE_CUSTOMER);
        String noMatch = bearerFor("no-match@example.test", "11999994104", Role.ROLE_CUSTOMER);
        String suggestionsPath = path + "/suggestions";
        expectError(mvc.perform(get(suggestionsPath)), 401, suggestionsPath);

        mvc.perform(multipart(HttpMethod.PUT, path).header(HttpHeaders.AUTHORIZATION, viewer)
                .param("name", "Meu perfil").param("interests", " Design ", "design", "Música")
                .param("goals", "HIRE", "PARTNERSHIP"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.interests[0]").value("design"))
                .andExpect(jsonPath("$.interests[1]").value("música"))
                .andExpect(jsonPath("$.interests.length()").value(2));
        mvc.perform(multipart(HttpMethod.PUT, path).header(HttpHeaders.AUTHORIZATION, bestMatch)
                .param("name", "Ana").param("interests", "DESIGN", "música")
                .param("goals", "GET_HIRED"))
                .andExpect(status().isOk());
        mvc.perform(multipart(HttpMethod.PUT, path).header(HttpHeaders.AUTHORIZATION, goalMatch)
                .param("name", "Bruna").param("goals", "PARTNERSHIP"))
                .andExpect(status().isOk());
        mvc.perform(multipart(HttpMethod.PUT, path).header(HttpHeaders.AUTHORIZATION, noMatch)
                .param("name", "Caio").param("goals", "HIRE"))
                .andExpect(status().isOk());
        mvc.perform(get(suggestionsPath).header(HttpHeaders.AUTHORIZATION, viewer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].name").value("Ana"))
                .andExpect(jsonPath("$[0].sharedInterests.length()").value(2))
                .andExpect(jsonPath("$[0].matchedGoals[0]").value("GET_HIRED"))
                .andExpect(jsonPath("$[1].name").value("Bruna"))
                .andExpect(jsonPath("$[1].matchedGoals[0]").value("PARTNERSHIP"));

        mvc.perform(multipart(HttpMethod.PUT, path).header(HttpHeaders.AUTHORIZATION, viewer)
                .param("name", "Meu perfil"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.goals").isEmpty());
        mvc.perform(get(suggestionsPath).header(HttpHeaders.AUTHORIZATION, viewer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void passwordResetEmailExpiresAndTokenCanOnlyBeConsumedOnce() throws Exception {
        String auth = "/v1/api/auth";
        String email = "password-reset@example.test";
        String registration = """
                {"name":"Pessoa Teste","email":"password-reset@example.test","password":"old-password","phone":"11999997210",
                 "birthDate":"1995-04-20","cpf":"153.509.460-56","passwordConfirmation":"old-password",
                 "address":{"zipCode":"01001-000","street":"Praça da Sé","number":"S/N","district":"Sé","city":"São Paulo","state":"SP"}}
                """;
        mvc.perform(post(auth + "/register").contentType(MediaType.APPLICATION_JSON).content(registration))
                .andExpect(status().isOk());
        String originalLogin = json.createObjectNode().put("email", email).put("password", "old-password").toString();
        String loginBody = mvc.perform(post(auth + "/login").contentType(MediaType.APPLICATION_JSON).content(originalLogin))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String refresh = json.createObjectNode().put("refreshToken", json.readTree(loginBody).get("refreshToken").asText()).toString();

        String requestPath = auth + "/forgot-password";
        String resetPath = auth + "/reset-password";
        String recovery = json.createObjectNode().put("email", email).toString();
        mvc.perform(post(requestPath).contentType(MediaType.APPLICATION_JSON)
                .content(recovery.replace(email, "unknown@example.test")))
                .andExpect(status().isAccepted()).andExpect(content().string(""));
        mvc.perform(post(requestPath).contentType(MediaType.APPLICATION_JSON).content(recovery))
                .andExpect(status().isAccepted()).andExpect(content().string(""));

        var messages = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mail, timeout(5000)).send(messages.capture());
        assertThat(messages.getValue().getTo()).containsExactly(email);
        String expired = resetTokenFrom(messages.getValue());
        assertThat(expired).matches("[A-Za-z0-9_-]{43}");
        UUID userId = users.findByEmail(email).orElseThrow().getId();
        transactions.executeWithoutResult(transaction -> {
            String hash = entityManager.createQuery("""
                    SELECT token.tokenHash FROM PasswordResetTokenJpaEntity token WHERE token.userId = :id
                    """, String.class).setParameter("id", userId).getSingleResult();
            assertThat(hash).hasSize(64).isNotEqualTo(expired);
            entityManager.createQuery("""
                    UPDATE PasswordResetTokenJpaEntity token SET token.expiresAt = :expiredAt WHERE token.userId = :id
                    """).setParameter("expiredAt", Instant.now().minusSeconds(1)).setParameter("id", userId).executeUpdate();
        });
        expectError(mvc.perform(post(resetPath).contentType(MediaType.APPLICATION_JSON)
                .content(resetBody(expired, "new-password"))), 400, resetPath);

        mvc.perform(post(requestPath).contentType(MediaType.APPLICATION_JSON).content(recovery))
                .andExpect(status().isAccepted());
        var delivered = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mail, timeout(5000).times(2)).send(delivered.capture());
        String valid = resetTokenFrom(delivered.getValue());
        assertThat(valid).isNotEqualTo(expired);
        expectError(mvc.perform(post(resetPath).contentType(MediaType.APPLICATION_JSON)
                .content(json.createObjectNode().put("token", valid).put("password", "new-password")
                        .put("passwordConfirmation", "wrong-password").toString())), 400, resetPath);

        String reset = resetBody(valid, "new-password");
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> mvc.perform(post(resetPath).contentType(MediaType.APPLICATION_JSON).content(reset))
                    .andReturn().getResponse().getStatus());
            var second = executor.submit(() -> mvc.perform(post(resetPath).contentType(MediaType.APPLICATION_JSON).content(reset))
                    .andReturn().getResponse().getStatus());
            assertThat(List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(204, 400);
        }
        expectError(mvc.perform(post(auth + "/login").contentType(MediaType.APPLICATION_JSON).content(originalLogin)),
                401, auth + "/login");
        expectError(mvc.perform(post(auth + "/refresh").contentType(MediaType.APPLICATION_JSON).content(refresh)),
                401, auth + "/refresh");
        mvc.perform(post(auth + "/login").contentType(MediaType.APPLICATION_JSON)
                .content(originalLogin.replace("old-password", "new-password")))
                .andExpect(status().isOk());
    }

    private String resetTokenFrom(SimpleMailMessage message) {
        return message.getText().lines()
                .filter(line -> line.contains("/redefinir-senha#")).findFirst().orElseThrow()
                .split("#", 2)[1];
    }

    private String resetBody(String token, String password) {
        return json.createObjectNode().put("token", token).put("password", password)
                .put("passwordConfirmation", password).toString();
    }

    @Test
    void googleCreatesParticipantAndUsesSubjectOnLaterLogins() throws Exception {
        String path = "/v1/api/auth/google";
        String email = "social-new@gmail.com";
        String credential = "first-google-credential";
        prepareGoogle(credential, "google-first-subject", email, true);
        String body = json.createObjectNode().put("credential", credential).toString();
        String session = mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.refreshToken").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        User registered = users.findByEmail(email).orElseThrow();
        assertThat(registered.getRole()).isEqualTo(Role.ROLE_CUSTOMER);
        assertThat(registered.getGoogleSubject()).isEqualTo("google-first-subject");
        assertThat(registered.getPhone()).isNull();
        mvc.perform(get("/v1/api/auth/me").header(HttpHeaders.AUTHORIZATION,
                        "Bearer " + json.readTree(session).get("accessToken").asText()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.email").value(email));
        expectError(mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body)), 401, path);

        prepareGoogle("second-credential", "google-first-subject", "changed-google-email@gmail.com", true);
        mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON)
                .content(json.createObjectNode().put("credential", "second-credential").toString()))
                .andExpect(status().isOk());
        assertThat(users.findByEmail("changed-google-email@gmail.com")).isEmpty();
        assertThat(users.findByEmail(email).orElseThrow().getId()).isEqualTo(registered.getId());
    }

    @Test
    void googleLinksExistingAccountAndRequiresPasswordWhenGoogleDoesNotOwnEmail() throws Exception {
        String path = "/v1/api/auth/google";
        String authoritative = "ticketwave-link@gmail.com";
        bearerFor(authoritative, "11999998001", Role.ROLE_CUSTOMER);
        User existing = users.findByEmail(authoritative).orElseThrow();
        prepareGoogle("authoritative-credential", "google-link-subject", authoritative, true);
        mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON)
                .content(json.createObjectNode().put("credential", "authoritative-credential").toString()))
                .andExpect(status().isOk());
        User linked = users.findByEmail(authoritative).orElseThrow();
        assertThat(linked.getId()).isEqualTo(existing.getId());
        assertThat(linked.getGoogleSubject()).isEqualTo("google-link-subject");

        String thirdParty = "ticketwave-link@example.test";
        bearerFor(thirdParty, "11999998002", Role.ROLE_CUSTOMER);
        User thirdPartyUser = users.findByEmail(thirdParty).orElseThrow();
        thirdPartyUser.setPassword(passwords.encode("local-password"));
        users.save(thirdPartyUser);
        prepareGoogle("third-party-credential", "google-third-party-subject", thirdParty, false);
        var request = json.createObjectNode().put("credential", "third-party-credential");
        expectError(mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(request.toString())),
                428, path);
        expectError(mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON)
                .content(request.put("password", "wrong-password").toString())), 428, path);
        assertThat(users.findByEmail(thirdParty).orElseThrow().getGoogleSubject()).isNull();
        mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON)
                .content(request.put("password", "local-password").toString())).andExpect(status().isOk());
        assertThat(users.findByEmail(thirdParty).orElseThrow().getGoogleSubject()).isEqualTo("google-third-party-subject");
    }

    private void prepareGoogle(String credential, String subject, String email, boolean authoritative) throws Exception {
        String clientId = "ticketwave-test.apps.googleusercontent.com";
        when(google.clientId()).thenReturn(clientId);
        String challenge = mvc.perform(get("/v1/api/auth/google/challenge"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.clientId").value(clientId))
                .andReturn().getResponse().getContentAsString();
        String nonce = json.readTree(challenge).get("nonce").asText();
        when(google.verify(credential)).thenReturn(new GoogleIdentityVerifier.Identity(
                subject, email, "Conta Google Teste", nonce, authoritative));
    }

    @Test
    void createsPfAndPjOrganizationsWithAuthenticatedOwnerAndPrivateDocument() throws Exception {
        String path = "/v1/api/organizations";
        String email = "organization-owner@example.test";
        String ownerToken = bearerFor(email, "11999998210", Role.ROLE_CUSTOMER);
        UUID ownerId = users.findByEmail(email).orElseThrow().getId();
        String individual = """
                {"name":"  Eventos Independentes  ","type":"PF","userId":"00000000-0000-0000-0000-000000000001","role":"ADMIN"}
                """;
        expectError(mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(individual)), 401, path);

        String body = mvc.perform(post(path).header(HttpHeaders.AUTHORIZATION, ownerToken)
                .contentType(MediaType.APPLICATION_JSON).content(individual))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.name").value("Eventos Independentes"))
                .andExpect(jsonPath("$.type").value("PF"))
                .andExpect(jsonPath("$.role").value("OWNER"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andReturn().getResponse().getContentAsString();
        UUID individualId = UUID.fromString(json.readTree(body).get("id").asText());
        assertThat(organizations.findById(individualId).orElseThrow().getDocumentCiphertext()).isNull();
        assertThat(organizationMembers.findAll()).anySatisfy(member -> {
            assertThat(member.getOrganizationId()).isEqualTo(individualId);
            assertThat(member.getUserId()).isEqualTo(ownerId);
            assertThat(member.getRole()).isEqualTo(OrganizationMemberRole.OWNER);
        });

        for (String document : List.of("529.982.247-25", "11.222.333/0001-81", "12.abc.345/01de-35")) {
            String type = document.length() == 14 ? "PF" : "PJ";
            String company = json.createObjectNode().put("name", "Organização com documento")
                    .put("type", type).put("document", document).toString();
            String response = mvc.perform(post(path).header(HttpHeaders.AUTHORIZATION, ownerToken)
                    .contentType(MediaType.APPLICATION_JSON).content(company))
                    .andExpect(status().isCreated()).andExpect(jsonPath("$.type").value(type))
                    .andExpect(jsonPath("$.role").value("OWNER")).andExpect(jsonPath("$.document").doesNotExist())
                    .andExpect(jsonPath("$.documentCiphertext").doesNotExist())
                    .andReturn().getResponse().getContentAsString();
            String normalized = document.replaceAll("[./-]", "");
            assertThat(response).doesNotContain(document, normalized);
            UUID organizationId = UUID.fromString(json.readTree(response).get("id").asText());
            byte[] encrypted = organizations.findById(organizationId).orElseThrow().getDocumentCiphertext();
            assertThat(encrypted).hasSize(normalized.length() + 28);
            assertThat(new String(encrypted, StandardCharsets.ISO_8859_1)).doesNotContain(normalized);
        }

        assertThatThrownBy(() -> organizationMembers.saveAndFlush(
                new OrganizationMemberJpaEntity(individualId, ownerId, OrganizationMemberRole.OWNER)))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(users.findById(ownerId).orElseThrow().getRole()).isEqualTo(Role.ROLE_CUSTOMER);
    }

    @Test
    void rejectsInvalidOrganizationsWithoutCreatingMemberships() throws Exception {
        String path = "/v1/api/organizations";
        String token = bearerFor("invalid-org@example.test", "11999998211", Role.ROLE_CUSTOMER);
        long organizationCount = organizations.count();
        long membershipCount = organizationMembers.count();

        for (String body : List.of(
                "{\"name\":\" \",\"type\":\"PF\"}",
                "{\"name\":\"Empresa sem tipo\"}",
                "{\"name\":\"Tipo inválido\",\"type\":\"OUTRO\"}",
                "{\"name\":\"Empresa sem documento\",\"type\":\"PJ\"}",
                "{\"name\":\"Empresa com documento inválido\",\"type\":\"PJ\",\"document\":\"11.222.333/0001-82\"}",
                "{\"name\":\"Pessoa com documento inválido\",\"type\":\"PF\",\"document\":\"111.111.111-11\"}")) {
            expectError(mvc.perform(post(path).header(HttpHeaders.AUTHORIZATION, token)
                    .contentType(MediaType.APPLICATION_JSON).content(body)), 400, path);
        }

        assertThat(organizations.count()).isEqualTo(organizationCount);
        assertThat(organizationMembers.count()).isEqualTo(membershipCount);
    }

    @Test
    void rollsBackOrganizationWhenOwnerMembershipFails() throws Exception {
        String path = "/v1/api/organizations";
        String token = bearerFor("rollback-org@example.test", "11999998212", Role.ROLE_CUSTOMER);
        long organizationCount = organizations.count();
        long membershipCount = organizationMembers.count();

        doAnswer(invocation -> {
            OrganizationMemberJpaEntity member = invocation.getArgument(0);
            assertThat(organizations.findById(member.getOrganizationId())).isPresent();
            throw new IllegalStateException("Falha simulada ao gravar o vínculo");
        }).when(organizationMembers).saveAndFlush(any(OrganizationMemberJpaEntity.class));

        expectError(mvc.perform(post(path).header(HttpHeaders.AUTHORIZATION, token)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"name":"Organização com falha","type":"PF"}
                        """)), 500, path);
        verify(organizationMembers).saveAndFlush(any(OrganizationMemberJpaEntity.class));
        assertThat(organizations.count()).isEqualTo(organizationCount);
        assertThat(organizationMembers.count()).isEqualTo(membershipCount);
    }

    @Test
    @Transactional
    void organizerOnboardingResumesAndRequiresApprovalOnlyForPaidPublication() throws Exception {
        String organizationsPath = "/v1/api/organizations";
        String onboarding = organizationsPath + "/onboarding";
        String eventPath = "/v1/api/event";
        String ownerEmail = "onboarding-owner@example.test";
        String owner = bearerFor(ownerEmail, "11999998411", Role.ROLE_CUSTOMER);
        String outsider = bearerFor("onboarding-outsider@example.test", "11999998412", Role.ROLE_CUSTOMER);
        expectError(mvc.perform(get(onboarding)), 401, onboarding);
        mvc.perform(get(onboarding).header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));

        String body = mvc.perform(post(organizationsPath).header(HttpHeaders.AUTHORIZATION, owner)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"name":"Organização de teste","type":"PF"}
                        """)).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String organizationId = json.readTree(body).get("id").asText();
        String profilePath = organizationsPath + "/" + organizationId + "/commercial-profile";
        expectError(mvc.perform(put(profilePath).header(HttpHeaders.AUTHORIZATION, outsider)
                .contentType(MediaType.APPLICATION_JSON).content("{}")), 403, profilePath);
        expectError(mvc.perform(put(profilePath).header(HttpHeaders.AUTHORIZATION, owner)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"contactEmail":"inválido"}
                        """)), 400, profilePath);
        mvc.perform(put(profilePath).header(HttpHeaders.AUTHORIZATION, owner)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"commercialName":"  Organiza Eventos  ","financialStatus":"APPROVED"}
                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.commercialName").value("Organiza Eventos"))
                .andExpect(jsonPath("$.financialStatus").value("PENDING"))
                .andExpect(jsonPath("$.pending[0]").value("CONTACT_EMAIL"))
                .andExpect(jsonPath("$.pending[1]").value("FINANCIAL_APPROVAL"));
        entityManager.flush();
        entityManager.clear();
        mvc.perform(get(onboarding).header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].commercialName").value("Organiza Eventos"))
                .andExpect(jsonPath("$[0].document").doesNotExist());
        mvc.perform(get(onboarding).header(HttpHeaders.AUTHORIZATION, outsider))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        assertThat(users.findByEmail(ownerEmail).orElseThrow().getRole()).isEqualTo(Role.ROLE_CUSTOMER);

        ObjectNode event = json.readValue(eventWithReferences("""
                {"title":"Rascunho pago","shortDescription":"Resumo","description":"Descrição",
                 "startDate":"2099-01-01T10:00:00","endDate":"2099-01-01T11:00:00",
                 "capacity":50,"ticketPrice":25,"eventType":"PRESENTIAL",
                 "categoryId":"00000000-0000-0000-0000-000000000001",
                 "venueId":"00000000-0000-0000-0000-000000000002"}
                """, "-onboarding"), ObjectNode.class).put("organizationId", organizationId);
        expectError(mvc.perform(post(eventPath).header(HttpHeaders.AUTHORIZATION, outsider)
                .contentType(MediaType.APPLICATION_JSON).content(event.toString())), 403, eventPath);
        String paidBody = mvc.perform(post(eventPath).header(HttpHeaders.AUTHORIZATION, owner)
                .contentType(MediaType.APPLICATION_JSON).content(event.toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.eventStatus").value("DRAFT"))
                .andExpect(jsonPath("$.organizationId").value(organizationId))
                .andReturn().getResponse().getContentAsString();
        String paidPath = eventPath + "/" + json.readTree(paidBody).get("id").asText();
        String publishPaidPath = paidPath + "/publish";
        expectError(mvc.perform(patch(publishPaidPath).header(HttpHeaders.AUTHORIZATION, outsider)),
                403, publishPaidPath);
        expectError(mvc.perform(patch(publishPaidPath).header(HttpHeaders.AUTHORIZATION, owner)),
                409, publishPaidPath);
        mvc.perform(get(eventPath + "/mine").header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content[0].status").value("DRAFT"));

        String freeBody = mvc.perform(post(eventPath).header(HttpHeaders.AUTHORIZATION, owner)
                .contentType(MediaType.APPLICATION_JSON)
                .content(event.deepCopy().put("title", "Evento gratuito").put("ticketPrice", 0).toString()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String freePath = eventPath + "/" + json.readTree(freeBody).get("id").asText();
        mvc.perform(patch(freePath + "/publish").header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(status().isOk()).andExpect(jsonPath("$.published").value(true));
        expectError(mvc.perform(put(freePath).header(HttpHeaders.AUTHORIZATION, owner)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"ticketPrice":15}
                        """)), 409, freePath);

        entityManager.createQuery("""
                UPDATE OrganizationJpaEntity SET financialStatus = :status WHERE id = :id
                """).setParameter("status", OrganizationFinancialStatus.APPROVED)
                .setParameter("id", UUID.fromString(organizationId)).executeUpdate();
        entityManager.clear();
        mvc.perform(patch(publishPaidPath).header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(status().isOk()).andExpect(jsonPath("$.published").value(true));
    }

    @Test
    @Transactional
    void organizationAdminManagesEventWhileOtherMembershipsAndOrganizationsRemainIsolated() throws Exception {
        String path = "/v1/api/event";
        String owner = bearerFor("org-event-owner@example.test", "11999998421", Role.ROLE_CUSTOMER);
        String admin = bearerFor("org-event-admin@example.test", "11999998422", Role.ROLE_CUSTOMER);
        String finance = bearerFor("org-event-finance@example.test", "11999998423", Role.ROLE_CUSTOMER);
        String operator = bearerFor("org-event-operator@example.test", "11999998426", Role.ROLE_CUSTOMER);
        String secondOwner = bearerFor("org-event-second-owner@example.test", "11999998424", Role.ROLE_CUSTOMER);
        String unaffiliated = bearerFor("org-event-unaffiliated@example.test", "11999998425", Role.ROLE_ADMIN);
        UUID secondOwnerId = users.findByEmail("org-event-second-owner@example.test").orElseThrow().getId();
        UUID ownerId = users.findByEmail("org-event-owner@example.test").orElseThrow().getId();
        UUID adminId = users.findByEmail("org-event-admin@example.test").orElseThrow().getId();
        UUID financeId = users.findByEmail("org-event-finance@example.test").orElseThrow().getId();
        UUID operatorId = users.findByEmail("org-event-operator@example.test").orElseThrow().getId();
        UUID organizationId = organizationFor(ownerId, "Organização A");
        UUID otherOrganizationId = organizationFor(secondOwnerId, "Organização B");
        organizationMembers.saveAndFlush(new OrganizationMemberJpaEntity(organizationId, adminId, OrganizationMemberRole.ADMIN));
        organizationMembers.saveAndFlush(new OrganizationMemberJpaEntity(organizationId, financeId, OrganizationMemberRole.FINANCEIRO));
        organizationMembers.saveAndFlush(new OrganizationMemberJpaEntity(organizationId, operatorId, OrganizationMemberRole.OPERADOR));

        ObjectNode event = json.readValue(eventWithReferences("""
                {"title":"Evento da equipe","shortDescription":"Resumo","description":"Descrição",
                 "startDate":"2099-01-01T10:00:00","endDate":"2099-01-01T11:00:00",
                 "capacity":20,"ticketPrice":0,"eventType":"PRESENTIAL",
                 "categoryId":"00000000-0000-0000-0000-000000000001",
                 "venueId":"00000000-0000-0000-0000-000000000002"}
                """, "-org-team"), ObjectNode.class);
        expectError(mvc.perform(post(path).header(HttpHeaders.AUTHORIZATION, owner)
                .contentType(MediaType.APPLICATION_JSON).content(event.toString())), 400, path);
        String created = mvc.perform(post(path).header(HttpHeaders.AUTHORIZATION, owner)
                .contentType(MediaType.APPLICATION_JSON).content(event.put("organizationId", organizationId.toString()).toString()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        UUID eventId = UUID.fromString(json.readTree(created).get("id").asText());
        String item = path + "/" + eventId;
        String otherBody = mvc.perform(post(path).header(HttpHeaders.AUTHORIZATION, secondOwner)
                .contentType(MediaType.APPLICATION_JSON).content(event.deepCopy().put("title", "Evento privado da organização B")
                        .put("organizationId", otherOrganizationId.toString()).toString()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        UUID otherEventId = UUID.fromString(json.readTree(otherBody).get("id").asText());
        String otherItem = path + "/" + otherEventId;

        var image = new EventImageJpaEntity();
        image.setEvent(entityManager.getReference(EventJpaEntity.class, otherEventId));
        image.setImageUrl("https://storage.example.test/banner.png");
        image.setImageKey("fixture/banner.png");
        image.setCover(true);
        image.setDisplayOrder(1);
        image.setWidth(10);
        image.setHeight(10);
        image.setSize(100L);
        image.setFileName("banner.png");
        image.setContentType("image/png");
        entityManager.persist(image);
        entityManager.flush();
        assertThat(eventImages.findManagedImage(image.getId(), adminId)).isEmpty();
        assertThat(eventImages.findManagedImage(image.getId(), secondOwnerId)).isPresent();

        entityManager.createQuery("UPDATE Event e SET e.totalTicketsSold = 3 WHERE e.id = :id")
                .setParameter("id", eventId).executeUpdate();
        entityManager.createQuery("UPDATE Event e SET e.totalTicketsSold = 9 WHERE e.id = :id")
                .setParameter("id", otherEventId).executeUpdate();
        entityManager.clear();

        expectError(mvc.perform(get(otherItem).header(HttpHeaders.AUTHORIZATION, admin)), 404, otherItem);
        expectError(mvc.perform(get(item).header(HttpHeaders.AUTHORIZATION, secondOwner)), 404, item);
        expectError(mvc.perform(get(item).header(HttpHeaders.AUTHORIZATION, unaffiliated)), 404, item);
        expectError(mvc.perform(put(otherItem).header(HttpHeaders.AUTHORIZATION, admin)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"title":"Título indevido"}
                        """)), 403, otherItem);
        expectError(mvc.perform(patch(otherItem + "/publish").header(HttpHeaders.AUTHORIZATION, admin)),
                403, otherItem + "/publish");
        expectError(mvc.perform(patch(otherItem + "/cancel").header(HttpHeaders.AUTHORIZATION, admin)),
                403, otherItem + "/cancel");
        expectError(mvc.perform(delete(otherItem).header(HttpHeaders.AUTHORIZATION, admin)), 403, otherItem);
        mvc.perform(get(otherItem).header(HttpHeaders.AUTHORIZATION, secondOwner))
                .andExpect(status().isOk()).andExpect(jsonPath("$.eventStatus").value("DRAFT"))
                .andExpect(jsonPath("$.title").value("Evento privado da organização B"));

        mvc.perform(get(item).header(HttpHeaders.AUTHORIZATION, operator)).andExpect(status().isOk());
        mvc.perform(put(item).header(HttpHeaders.AUTHORIZATION, operator)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"title":"Rascunho editado pelo operador"}
                        """))
                .andExpect(status().isOk()).andExpect(jsonPath("$.title").value("Rascunho editado pelo operador"));
        expectError(mvc.perform(patch(item + "/publish").header(HttpHeaders.AUTHORIZATION, operator)),
                403, item + "/publish");
        expectError(mvc.perform(delete(item).header(HttpHeaders.AUTHORIZATION, operator)), 403, item);

        String report = "/v1/api/organizations/" + organizationId + "/reports/events";
        String otherReport = "/v1/api/organizations/" + otherOrganizationId + "/reports/events";
        expectError(mvc.perform(get(report)), 401, report);
        expectError(mvc.perform(get(report).header(HttpHeaders.AUTHORIZATION, unaffiliated)), 403, report);
        mvc.perform(get(report).header(HttpHeaders.AUTHORIZATION, finance))
                .andExpect(status().isOk()).andExpect(jsonPath("$.byStatus[0].ticketsSold").value(3));
        expectError(mvc.perform(get(otherReport).header(HttpHeaders.AUTHORIZATION, finance)), 403, otherReport);
        expectError(mvc.perform(get(report).header(HttpHeaders.AUTHORIZATION, secondOwner)), 403, report);
        expectError(mvc.perform(get(otherReport).header(HttpHeaders.AUTHORIZATION, admin)), 403, otherReport);
        expectError(mvc.perform(get(report).header(HttpHeaders.AUTHORIZATION, operator)), 403, report);
        mvc.perform(get(report).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.organizationId").value(organizationId.toString()))
                .andExpect(jsonPath("$.byStatus.length()").value(1))
                .andExpect(jsonPath("$.byStatus[0].status").value("DRAFT"))
                .andExpect(jsonPath("$.byStatus[0].events").value(1))
                .andExpect(jsonPath("$.byStatus[0].ticketsSold").value(3));
        mvc.perform(get(otherReport).header(HttpHeaders.AUTHORIZATION, secondOwner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.byStatus.length()").value(1))
                .andExpect(jsonPath("$.byStatus[0].events").value(1))
                .andExpect(jsonPath("$.byStatus[0].ticketsSold").value(9));
        mvc.perform(get(path + "/mine").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].organizationId").value(organizationId.toString()));

        mvc.perform(get(path + "/mine").header(HttpHeaders.AUTHORIZATION, admin)
                .param("organizationId", organizationId.toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content[0].id").value(eventId.toString()));
        expectError(mvc.perform(get(path + "/mine").header(HttpHeaders.AUTHORIZATION, admin)
                .param("organizationId", otherOrganizationId.toString())), 403, path + "/mine");
        expectError(mvc.perform(get(item).header(HttpHeaders.AUTHORIZATION, finance)), 404, item);
        expectError(mvc.perform(put(item).header(HttpHeaders.AUTHORIZATION, finance)
                .contentType(MediaType.APPLICATION_JSON).content("{}")), 403, item);
        expectError(mvc.perform(post(path).header(HttpHeaders.AUTHORIZATION, admin).contentType(MediaType.APPLICATION_JSON)
                .content(event.deepCopy().put("organizationId", otherOrganizationId.toString()).toString())), 403, path);

        mvc.perform(put(item).header(HttpHeaders.AUTHORIZATION, admin)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"title":"Editado pela equipe","organizationId":"%s"}
                        """.formatted(otherOrganizationId)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.title").value("Editado pela equipe"))
                .andExpect(jsonPath("$.organizationId").value(organizationId.toString()));
        mvc.perform(patch(item + "/publish").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.published").value(true));
        mvc.perform(get(item).header(HttpHeaders.AUTHORIZATION, secondOwner))
                .andExpect(status().isOk()).andExpect(jsonPath("$.published").value(true));
        expectError(mvc.perform(put(item).header(HttpHeaders.AUTHORIZATION, operator)
                .contentType(MediaType.APPLICATION_JSON).content("{}")), 403, item);
        expectError(mvc.perform(get(report).header(HttpHeaders.AUTHORIZATION, secondOwner)), 403, report);

        assertThat(entityManager.createQuery("SELECT e.publishedBy.id FROM Event e WHERE e.id = :id", UUID.class)
                .setParameter("id", eventId).getSingleResult()).isEqualTo(adminId);
        assertThat(entityManager.createQuery("SELECT e.organizer.id FROM Event e WHERE e.id = :id", UUID.class)
                .setParameter("id", eventId).getSingleResult()).isEqualTo(ownerId);
        mvc.perform(patch(item + "/cancel").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.eventStatus").value("CANCELLED"));
    }

    @Test
    void publicOrganizationProfileExposesOnlyPublicFieldsAndPublishedEvents() throws Exception {
        String ownerEmail = "public-organization-owner@example.test";
        String outsiderEmail = "public-organization-other@example.test";
        String owner = bearerFor(ownerEmail, "11999998481", Role.ROLE_CUSTOMER);
        String outsider = bearerFor(outsiderEmail, "11999998482", Role.ROLE_CUSTOMER);
        UUID organization = organizationFor(users.findByEmail(ownerEmail).orElseThrow().getId(), "Nome cadastral privado");
        UUID other = organizationFor(users.findByEmail(outsiderEmail).orElseThrow().getId(), "Outra organização");
        String base = "/v1/api/organizations/";
        String settings = base + organization + "/public-profile";
        String profile = "/v1/api/public/organizations/agenda-litoral";
        String branding = """
                {"commercialName":"Agenda Litoral","contactEmail":"privado@example.test","description":"Encontros no litoral"}
                """;
        String publication = """
                {"slug":"agenda-litoral","logoUrl":"https://assets.example.test/logo.png"}
                """;

        expectError(mvc.perform(get(profile)), 404, profile);
        expectError(mvc.perform(put(settings).header(HttpHeaders.AUTHORIZATION, outsider)
                .contentType(MediaType.APPLICATION_JSON).content(publication)), 403, settings);
        for (var id : List.of(organization, other)) {
            mvc.perform(put(base + id + "/commercial-profile")
                    .header(HttpHeaders.AUTHORIZATION, id.equals(organization) ? owner : outsider)
                    .contentType(MediaType.APPLICATION_JSON).content(branding)).andExpect(status().isOk());
        }
        expectError(mvc.perform(put(settings).header(HttpHeaders.AUTHORIZATION, owner)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"slug":"Agenda Litoral","logoUrl":"https://assets.example.test/logo.png"}
                        """)), 400, settings);
        expectError(mvc.perform(put(settings).header(HttpHeaders.AUTHORIZATION, owner)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"slug":"agenda-litoral","logoUrl":"http://assets.example.test/logo.png"}
                        """)), 400, settings);
        mvc.perform(put(settings).header(HttpHeaders.AUTHORIZATION, owner)
                .contentType(MediaType.APPLICATION_JSON).content(publication))
                .andExpect(status().isOk()).andExpect(jsonPath("$.publicSlug").value("agenda-litoral"));
        String otherSettings = base + other + "/public-profile";
        expectError(mvc.perform(put(otherSettings).header(HttpHeaders.AUTHORIZATION, outsider)
                .contentType(MediaType.APPLICATION_JSON).content(publication)), 409, otherSettings);

        String published = createPublicProfileEvent(organization, owner, "Encontro publicado");
        createPublicProfileEvent(organization, owner, "Encontro em rascunho");
        String cancelled = createPublicProfileEvent(organization, owner, "Encontro cancelado");
        String otherPublished = createPublicProfileEvent(other, outsider, "Encontro da outra organização");
        for (var id : List.of(published, cancelled, otherPublished)) {
            mvc.perform(patch("/v1/api/event/" + id + "/publish")
                    .header(HttpHeaders.AUTHORIZATION, id.equals(otherPublished) ? outsider : owner))
                    .andExpect(status().isOk());
        }
        mvc.perform(patch("/v1/api/event/" + cancelled + "/cancel").header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(status().isOk());

        String result = mvc.perform(get(profile)).andExpect(status().isOk())
                .andExpect(jsonPath("$.commercialName").value("Agenda Litoral"))
                .andExpect(jsonPath("$.description").value("Encontros no litoral"))
                .andExpect(jsonPath("$.logoUrl").value("https://assets.example.test/logo.png"))
                .andExpect(jsonPath("$.slug").value("agenda-litoral"))
                .andExpect(jsonPath("$.events.content.length()").value(1))
                .andExpect(jsonPath("$.events.content[0].title").value("Encontro publicado"))
                .andReturn().getResponse().getContentAsString();
        assertThat((Iterable<String>) json.readTree(result)::fieldNames)
                .containsExactlyInAnyOrder("commercialName", "description", "logoUrl", "slug", "events");
        assertThat((Iterable<String>) json.readTree(result).at("/events/content/0")::fieldNames)
                .containsExactlyInAnyOrder("slug", "title", "shortDescription", "startDate");
        assertThat(result).doesNotContain("Nome cadastral privado", "privado@example.test");

        mvc.perform(put(settings).header(HttpHeaders.AUTHORIZATION, owner)
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isOk());
        expectError(mvc.perform(get(profile)), 404, profile);
    }

    private String createPublicProfileEvent(UUID organization, String token, String title) throws Exception {
        ObjectNode event = json.readValue(eventWithReferences("""
                {"shortDescription":"Resumo","description":"Descrição",
                 "startDate":"2099-01-01T10:00:00","endDate":"2099-01-01T11:00:00",
                 "capacity":20,"ticketPrice":0,"eventType":"PRESENTIAL",
                 "categoryId":"00000000-0000-0000-0000-000000000001",
                 "venueId":"00000000-0000-0000-0000-000000000002"}
                """, "-public-" + UUID.randomUUID()), ObjectNode.class)
                .put("organizationId", organization.toString()).put("title", title);
        String response = mvc.perform(post("/v1/api/event").header(HttpHeaders.AUTHORIZATION, token)
                .contentType(MediaType.APPLICATION_JSON).content(event.toString()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(response).get("id").asText();
    }

    @Test
    void organizationAuditIsScopedAndAppendOnly() throws Exception {
        String ownerEmail = "audit-owner@example.test";
        String memberEmail = "audit-member@example.test";
        String owner = bearerFor(ownerEmail, "11999998491", Role.ROLE_CUSTOMER);
        String member = bearerFor(memberEmail, "11999998492", Role.ROLE_ADMIN);
        UUID ownerId = users.findByEmail(ownerEmail).orElseThrow().getId();
        UUID memberId = users.findByEmail(memberEmail).orElseThrow().getId();
        UUID organization = organizationFor(ownerId, "Organização auditada");
        UUID other = organizationFor(memberId, "Outra organização auditada");
        var membership = organizationMembers.saveAndFlush(
                new OrganizationMemberJpaEntity(organization, memberId, OrganizationMemberRole.OPERADOR));
        String base = "/v1/api/organizations/" + organization;
        String audit = base + "/audit";
        String otherAudit = "/v1/api/organizations/" + other + "/audit";

        expectError(mvc.perform(get(audit)), 401, audit);
        expectError(mvc.perform(get(otherAudit).header(HttpHeaders.AUTHORIZATION, owner)), 403, otherAudit);
        mvc.perform(put(base + "/members/" + memberId).header(HttpHeaders.AUTHORIZATION, owner)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"role":"ADMIN"}
                        """)).andExpect(status().isOk());
        expectError(mvc.perform(get(audit).header(HttpHeaders.AUTHORIZATION, member)), 403, audit);
        mvc.perform(get(otherAudit).header(HttpHeaders.AUTHORIZATION, member))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content.length()").value(0));

        String result = mvc.perform(get(audit).header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(status().isOk()).andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].organizationId").value(organization.toString()))
                .andExpect(jsonPath("$.content[0].actorId").value(ownerId.toString()))
                .andExpect(jsonPath("$.content[0].actorType").value("USER"))
                .andExpect(jsonPath("$.content[0].resourceId").value(membership.getId().toString()))
                .andExpect(jsonPath("$.content[0].action").value("MEMBER_ROLE_CHANGED"))
                .andExpect(jsonPath("$.content[0].occurredAt").isString())
                .andExpect(jsonPath("$.content[0].result").value("SUCCESS"))
                .andExpect(jsonPath("$.content[0].previousValue").value("OPERADOR"))
                .andExpect(jsonPath("$.content[0].newValue").value("ADMIN"))
                .andReturn().getResponse().getContentAsString();
        assertThat(result).doesNotContain(ownerEmail, memberEmail);
        expectError(mvc.perform(get(audit).header(HttpHeaders.AUTHORIZATION, owner).param("page", "-1")), 400, audit);
        UUID entry = UUID.fromString(json.readTree(result).at("/content/0/id").asText());
        for (String sql : List.of("UPDATE organization_audit_log SET action = 'EVENT_DELETED' WHERE id = :id",
                "DELETE FROM organization_audit_log WHERE id = :id")) {
            assertThatThrownBy(() -> transactions.executeWithoutResult(status ->
                    entityManager.createNativeQuery(sql).setParameter("id", entry).executeUpdate()))
                    .hasMessageContaining("Organization audit records are append-only");
        }
        mvc.perform(get(audit).header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content[0].action").value("MEMBER_ROLE_CHANGED"));
    }

    @Test
    void switchesOrganizationContextWithSameTokenAndRejectsRevokedMembership() throws Exception {
        String ownerEmail = "context-owner@example.test";
        String colleagueEmail = "context-colleague@example.test";
        String owner = bearerFor(ownerEmail, "11999998471", Role.ROLE_CUSTOMER);
        String colleague = bearerFor(colleagueEmail, "11999998472", Role.ROLE_CUSTOMER);
        UUID ownerId = users.findByEmail(ownerEmail).orElseThrow().getId();
        UUID colleagueId = users.findByEmail(colleagueEmail).orElseThrow().getId();
        UUID first = organizationFor(ownerId, "Contexto A");
        UUID second = organizationFor(colleagueId, "Contexto B");
        organizationMembers.saveAndFlush(
                new OrganizationMemberJpaEntity(first, colleagueId, OrganizationMemberRole.ADMIN));

        String base = "/v1/api/organizations";
        String firstContext = base + "/" + first + "/context";
        String secondContext = base + "/" + second + "/context";
        String invalidContext = base + "/" + UUID.randomUUID() + "/context";
        expectError(mvc.perform(get(base)), 401, base);
        mvc.perform(get(base).header(HttpHeaders.AUTHORIZATION, colleague))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
        mvc.perform(get(firstContext).header(HttpHeaders.AUTHORIZATION, colleague))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.organization.role").value("ADMIN"))
                .andExpect(jsonPath("$.onboarding").doesNotExist());
        mvc.perform(get(secondContext).header(HttpHeaders.AUTHORIZATION, colleague))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.organization.role").value("OWNER"))
                .andExpect(jsonPath("$.onboarding.id").value(second.toString()));
        expectError(mvc.perform(get(invalidContext).header(HttpHeaders.AUTHORIZATION, colleague)), 403, invalidContext);
        expectError(mvc.perform(get(secondContext).header(HttpHeaders.AUTHORIZATION, owner)), 403, secondContext);

        String members = base + "/" + first + "/members";
        mvc.perform(delete(members + "/" + colleagueId).header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(status().isNoContent());
        expectError(mvc.perform(get(firstContext).header(HttpHeaders.AUTHORIZATION, colleague)), 403, firstContext);
        expectError(mvc.perform(get(members).header(HttpHeaders.AUTHORIZATION, colleague)), 403, members);
        mvc.perform(get(base).header(HttpHeaders.AUTHORIZATION, colleague))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(second.toString()));
    }

    @Test
    void organizationRolesAreContextualAndConcurrentRemovalKeepsAnActiveOwner() throws Exception {
        String owner = bearerFor("rbac-owner@example.test", "11999998431", Role.ROLE_CUSTOMER);
        String colleague = bearerFor("rbac-colleague@example.test", "11999998432", Role.ROLE_CUSTOMER);
        UUID ownerId = users.findByEmail("rbac-owner@example.test").orElseThrow().getId();
        UUID colleagueId = users.findByEmail("rbac-colleague@example.test").orElseThrow().getId();
        UUID organizationA = organizationFor(ownerId, "RBAC A");
        UUID organizationB = organizationFor(ownerId, "RBAC B");
        organizationMembers.saveAndFlush(new OrganizationMemberJpaEntity(organizationA, colleagueId, OrganizationMemberRole.OPERADOR));
        organizationMembers.saveAndFlush(new OrganizationMemberJpaEntity(organizationB, colleagueId, OrganizationMemberRole.OPERADOR));
        String a = "/v1/api/organizations/" + organizationA + "/members";
        String b = "/v1/api/organizations/" + organizationB + "/members";

        expectError(mvc.perform(delete(a + "/" + ownerId).header(HttpHeaders.AUTHORIZATION, owner)),
                409, a + "/" + ownerId);
        expectError(mvc.perform(put(a + "/" + ownerId).header(HttpHeaders.AUTHORIZATION, owner)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"role":"ADMIN"}
                        """)), 409, a + "/" + ownerId);
        mvc.perform(put(a + "/" + colleagueId).header(HttpHeaders.AUTHORIZATION, owner)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"role":"ADMIN"}
                        """)).andExpect(status().isOk()).andExpect(jsonPath("$.role").value("ADMIN"));
        mvc.perform(put(b + "/" + colleagueId).header(HttpHeaders.AUTHORIZATION, owner)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"role":"FINANCEIRO"}
                        """)).andExpect(status().isOk()).andExpect(jsonPath("$.role").value("FINANCEIRO"));
        mvc.perform(get(a).header(HttpHeaders.AUTHORIZATION, colleague))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
        expectError(mvc.perform(get(b).header(HttpHeaders.AUTHORIZATION, colleague)), 403, b);
        expectError(mvc.perform(put(a + "/" + colleagueId).header(HttpHeaders.AUTHORIZATION, colleague)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"role":"OWNER"}
                        """)), 403, a + "/" + colleagueId);
        assertThat(users.findById(colleagueId).orElseThrow().getRole()).isEqualTo(Role.ROLE_CUSTOMER);

        mvc.perform(put(a + "/" + colleagueId).header(HttpHeaders.AUTHORIZATION, owner)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"role":"OWNER"}
                        """)).andExpect(status().isOk());
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> mvc.perform(delete(a + "/" + ownerId).header(HttpHeaders.AUTHORIZATION, owner))
                    .andReturn().getResponse().getStatus());
            var second = executor.submit(() -> mvc.perform(delete(a + "/" + colleagueId).header(HttpHeaders.AUTHORIZATION, colleague))
                    .andReturn().getResponse().getStatus());
            assertThat(List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(204, 409);
        }
        assertThat(organizationMembers.countByOrganizationIdAndRoleAndStatus(
                organizationA, OrganizationMemberRole.OWNER,
                com.projeto.ticket_wave.modules.organizations.domain.OrganizationStatus.ACTIVE)).isEqualTo(1);
    }

    @Test
    void verificationRequiresIndependentReviewAndAuditsTransitionsWithoutRetainingDocuments() throws Exception {
        String base = "/v1/api/organizations";
        String ownerEmail = "verification-owner@example.test";
        String reviewerEmail = "verification-reviewer@example.test";
        String owner = bearerFor(ownerEmail, "11999998451", Role.ROLE_ADMIN);
        String reviewer = bearerFor(reviewerEmail, "11999998452", Role.ROLE_ADMIN);
        String participant = bearerFor("verification-participant@example.test", "11999998453", Role.ROLE_CUSTOMER);
        String created = mvc.perform(post(base).header(HttpHeaders.AUTHORIZATION, owner)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"name":"Empresa em verificação","type":"PJ","document":"11.222.333/0001-81"}
                        """)).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        UUID id = UUID.fromString(json.readTree(created).get("id").asText());
        String submit = base + "/" + id + "/verification/submit";
        String review = base + "/" + id + "/verification/review";
        String queue = base + "/verification/queue";
        String approved = """
                {"status":"APPROVED"}
                """;
        expectError(mvc.perform(patch(review).header(HttpHeaders.AUTHORIZATION, reviewer)
                .contentType(MediaType.APPLICATION_JSON).content(approved)), 409, review);
        expectError(mvc.perform(post(submit).header(HttpHeaders.AUTHORIZATION, participant)
                .contentType(MediaType.APPLICATION_JSON).content("{}")), 403, submit);
        mvc.perform(post(submit).header(HttpHeaders.AUTHORIZATION, owner)
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("IN_REVIEW"))
                .andExpect(jsonPath("$.documentAvailable").value(true)).andExpect(jsonPath("$.document").doesNotExist());
        expectError(mvc.perform(post(submit).header(HttpHeaders.AUTHORIZATION, owner)
                .contentType(MediaType.APPLICATION_JSON).content("{}")), 409, submit);
        expectError(mvc.perform(patch(review).header(HttpHeaders.AUTHORIZATION, owner)
                .contentType(MediaType.APPLICATION_JSON).content(approved)), 403, review);
        expectError(mvc.perform(patch(review).header(HttpHeaders.AUTHORIZATION, participant)
                .contentType(MediaType.APPLICATION_JSON).content(approved)), 403, review);
        mvc.perform(get(queue).header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content").isEmpty());
        mvc.perform(get(queue).header(HttpHeaders.AUTHORIZATION, reviewer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content[0].id").value(id.toString()))
                .andExpect(jsonPath("$.content[0].documentCiphertext").doesNotExist());

        expectError(mvc.perform(patch(review).header(HttpHeaders.AUTHORIZATION, reviewer)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"status":"REJECTED"}
                        """)), 400, review);
        mvc.perform(patch(review).header(HttpHeaders.AUTHORIZATION, reviewer)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"status":"REJECTED","reason":"INVALID_DOCUMENT"}
                        """))
                .andExpect(status().isOk()).andExpect(jsonPath("$.reason").value("INVALID_DOCUMENT"))
                .andExpect(jsonPath("$.documentAvailable").value(false));
        assertThat(organizations.findById(id).orElseThrow().getDocumentCiphertext()).isNull();
        mvc.perform(get(base + "/onboarding").header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].verificationStatus").value("REJECTED"))
                .andExpect(jsonPath("$[0].verificationReason").value("INVALID_DOCUMENT"));
        expectError(mvc.perform(post(submit).header(HttpHeaders.AUTHORIZATION, owner)
                .contentType(MediaType.APPLICATION_JSON).content("{}")), 400, submit);

        mvc.perform(post(submit).header(HttpHeaders.AUTHORIZATION, owner)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"document":"12.ABC.345/01DE-35"}
                        """))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("IN_REVIEW"));
        mvc.perform(patch(review).header(HttpHeaders.AUTHORIZATION, reviewer)
                .contentType(MediaType.APPLICATION_JSON).content(approved))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.documentAvailable").value(false));
        var organization = organizations.findById(id).orElseThrow();
        assertThat(organization.getDocumentCiphertext()).isNull();
        assertThat(organization.getFinancialStatus()).isEqualTo(OrganizationFinancialStatus.PENDING);
        expectError(mvc.perform(patch(review).header(HttpHeaders.AUTHORIZATION, reviewer)
                .contentType(MediaType.APPLICATION_JSON).content(approved)), 409, review);

        var history = verificationHistory.findAllByOrganizationIdOrderByCreatedDateAscIdAsc(id);
        assertThat(history).extracting(VerificationHistoryJpaEntity::getNextStatus)
                .containsExactly(VerificationStatus.IN_REVIEW, VerificationStatus.REJECTED,
                        VerificationStatus.IN_REVIEW, VerificationStatus.APPROVED);
        assertThat(history.getFirst().getActorId()).isEqualTo(users.findByEmail(ownerEmail).orElseThrow().getId());
        assertThat(history.getLast().getActorId()).isEqualTo(users.findByEmail(reviewerEmail).orElseThrow().getId());
    }

    @Test
    @Transactional
    void stripeConnectAndCheckoutUseSignedWebhooksAndFulfillOnlyOnce() throws Exception {
        String email = "stripe-owner@example.test";
        String owner = bearerFor(email, "11999998461", Role.ROLE_CUSTOMER);
        String buyer = bearerFor("stripe-buyer@example.test", "11999998462", Role.ROLE_CUSTOMER);
        UUID organization = organizationFor(users.findByEmail(email).orElseThrow().getId(), "Stripe sandbox");
        String account = "acct_ticketwave_fixture";
        String receiving = "/v1/api/organizations/" + organization + "/receiving/onboarding";
        expectError(mvc.perform(post(receiving).header(HttpHeaders.AUTHORIZATION, owner)), 409, receiving);
        expectError(mvc.perform(post(receiving).header(HttpHeaders.AUTHORIZATION, buyer)), 403, receiving);
        entityManager.createQuery("UPDATE OrganizationJpaEntity SET verificationStatus = 'APPROVED' WHERE id = :id")
                .setParameter("id", organization).executeUpdate();
        entityManager.clear();
        when(stripe.createAccount(organization)).thenReturn(account);
        when(stripe.onboarding(account)).thenReturn("https://connect.stripe.com/setup/test");
        mvc.perform(post(receiving).header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(status().isOk()).andExpect(jsonPath("$.url").value("https://connect.stripe.com/setup/test"));
        assertThat(organizations.findById(organization).orElseThrow().getFinancialStatus())
                .isEqualTo(OrganizationFinancialStatus.PENDING);

        String eventPath = "/v1/api/event";
        var draft = json.readValue(eventWithReferences("""
                {"title":"Evento Stripe","shortDescription":"Resumo","description":"Descrição",
                 "startDate":"2099-01-01T10:00:00","endDate":"2099-01-01T11:00:00",
                 "capacity":5,"ticketPrice":25,"eventType":"PRESENTIAL",
                 "categoryId":"00000000-0000-0000-0000-000000000001",
                 "venueId":"00000000-0000-0000-0000-000000000002"}
                """, "-stripe"), ObjectNode.class).put("organizationId", organization.toString());
        String id = json.readTree(mvc.perform(post(eventPath).header(HttpHeaders.AUTHORIZATION, owner)
                .contentType(MediaType.APPLICATION_JSON).content(draft.toString())).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString()).get("id").asText();
        String event = eventPath + "/" + id;
        String batch = json.readTree(mvc.perform(post(event + "/batches").header(HttpHeaders.AUTHORIZATION, owner)
                .contentType(MediaType.APPLICATION_JSON).content(json.createObjectNode().put("name", "Lote")
                        .put("quantity", 5).put("price", 25).put("salesStart", Instant.now().minusSeconds(60).toString())
                        .put("salesEnd", Instant.now().plusSeconds(3600).toString()).toString()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("id").asText();
        expectError(mvc.perform(patch(event + "/publish").header(HttpHeaders.AUTHORIZATION, owner)), 409, event + "/publish");

        String auditPath = "/v1/api/organizations/" + organization + "/audit";
        mvc.perform(get(auditPath).header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.action == 'EVENT_PUBLISHED')]").isEmpty());

        String connect = "/v1/api/stripe/webhooks/connect";
        String accountEvent = """
                {"type":"account.updated","livemode":false,"account":"%s","data":{"object":{"id":"%s"}}}
                """.formatted(account, account);
        expectError(mvc.perform(post(connect).contentType(MediaType.APPLICATION_JSON).content(accountEvent)), 401, connect);
        when(stripe.receivingEnabled(account)).thenReturn(true);
        signedStripe(connect, accountEvent, "whsec_connect_fixture").andExpect(status().isNoContent());
        mvc.perform(patch(event + "/publish").header(HttpHeaders.AUTHORIZATION, owner)).andExpect(status().isOk());
        signedStripe(connect, accountEvent, "whsec_connect_fixture").andExpect(status().isNoContent());
        String auditResponse = mvc.perform(get(auditPath).header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.action == 'FINANCIAL_STATUS_CHANGED')].actorType").value("STRIPE"))
                .andExpect(jsonPath("$.content[?(@.action == 'FINANCIAL_STATUS_CHANGED')].previousValue").value("PENDING"))
                .andExpect(jsonPath("$.content[?(@.action == 'FINANCIAL_STATUS_CHANGED')].newValue").value("APPROVED"))
                .andExpect(jsonPath("$.content[?(@.action == 'EVENT_PUBLISHED')].resourceId").value(id))
                .andReturn().getResponse().getContentAsString();
        assertThat(auditResponse).doesNotContain(account, "connect.stripe.com");
        when(stripe.checkout(any(UUID.class), org.mockito.ArgumentMatchers.eq(5000L),
                org.mockito.ArgumentMatchers.eq(PaymentMethod.PIX), org.mockito.ArgumentMatchers.eq(account)))
                .thenReturn(new StripeGateway.Session("cs_test_pix_fixture", "https://checkout.stripe.com/c/pay/test"));
        String checkout = "/v1/api/orders/checkout";
        String request = json.createObjectNode().put("requestId", UUID.randomUUID().toString()).put("batchId", batch)
                .put("quantity", 2).put("paymentMethod", "PIX").toString();
        String response = mvc.perform(post(checkout).header(HttpHeaders.AUTHORIZATION, buyer)
                .contentType(MediaType.APPLICATION_JSON).content(request)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String orderId = json.readTree(response).get("orderId").asText();
        mvc.perform(post(checkout).header(HttpHeaders.AUTHORIZATION, buyer)
                .contentType(MediaType.APPLICATION_JSON).content(request)).andExpect(status().isOk())
                .andExpect(jsonPath("$.orderId").value(orderId));
        String order = "/v1/api/orders/" + orderId;
        expectError(mvc.perform(get(order).header(HttpHeaders.AUTHORIZATION, owner)), 404, order);

        String webhook = "/v1/api/stripe/webhooks/checkout";
        String payment = """
                {"type":"checkout.session.completed","livemode":false,"data":{"object":{
                  "object":"checkout.session","id":"cs_test_pix_fixture","mode":"payment","currency":"brl",
                  "amount_total":5000,"payment_status":"unpaid","metadata":{"order_id":"%s"}}}}
                """.formatted(orderId);
        signedStripe(webhook, payment, "whsec_checkout_fixture").andExpect(status().isNoContent());
        mvc.perform(get(order).header(HttpHeaders.AUTHORIZATION, buyer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING"));
        String success = payment.replace("checkout.session.completed","checkout.session.async_payment_succeeded")
                .replace("\"unpaid\"", "\"paid\"");
        expectError(signedStripe(webhook, success.replace("5000", "50"), "whsec_checkout_fixture"), 409, webhook);
        signedStripe(webhook, success, "whsec_checkout_fixture").andExpect(status().isNoContent());
        signedStripe(webhook, success, "whsec_checkout_fixture").andExpect(status().isNoContent());
        mvc.perform(get(order).header(HttpHeaders.AUTHORIZATION, buyer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PAID"));
        assertThat(entityManager.createQuery("SELECT count(t) FROM Ticket t WHERE t.order.id = :id", Long.class)
                .setParameter("id", UUID.fromString(orderId)).getSingleResult()).isEqualTo(2L);

        when(stripe.checkout(any(UUID.class), org.mockito.ArgumentMatchers.eq(2500L),
                org.mockito.ArgumentMatchers.eq(PaymentMethod.CREDIT_CARD), org.mockito.ArgumentMatchers.eq(account)))
                .thenReturn(new StripeGateway.Session("cs_test_card_fixture", "https://checkout.stripe.com/c/pay/card"));
        String card = json.createObjectNode().put("requestId", UUID.randomUUID().toString()).put("batchId", batch)
                .put("quantity", 1).put("paymentMethod", "CREDIT_CARD").toString();
        String cardId = json.readTree(mvc.perform(post(checkout).header(HttpHeaders.AUTHORIZATION, buyer)
                .contentType(MediaType.APPLICATION_JSON).content(card)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString()).get("orderId").asText();
        String cardEvent = payment.replace(orderId, cardId).replace("cs_test_pix_fixture", "cs_test_card_fixture")
                .replace("5000", "2500").replace("\"unpaid\"", "\"paid\"");
        signedStripe(webhook, cardEvent, "whsec_checkout_fixture").andExpect(status().isNoContent());
        mvc.perform(get("/v1/api/orders/" + cardId).header(HttpHeaders.AUTHORIZATION, buyer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PAID"));

        when(stripe.receivingEnabled(account)).thenReturn(false);
        signedStripe(connect, accountEvent, "whsec_connect_fixture").andExpect(status().isNoContent());
        expectError(mvc.perform(post(checkout).header(HttpHeaders.AUTHORIZATION, buyer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.readValue(card, ObjectNode.class).put("requestId", UUID.randomUUID().toString()).toString())),
                409, checkout);
    }

    private ResultActions signedStripe(String path, String body, String secret) throws Exception {
        long timestamp = Instant.now().getEpochSecond();
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String signature = HexFormat.of().formatHex(mac.doFinal((timestamp + "." + body).getBytes(StandardCharsets.UTF_8)));
        return mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).characterEncoding("UTF-8")
                .content(body).header("Stripe-Signature", "t=" + timestamp + ",v1=" + signature));
    }

    @Test
    void organizationInvitationIsBoundToRecipientExpiresAndCannotBeReused() throws Exception {
        String ownerEmail = "invite-owner@example.test";
        String recipientEmail = "invite-recipient@example.test";
        String owner = bearerFor(ownerEmail, "11999998501", Role.ROLE_CUSTOMER);
        String recipient = bearerFor(recipientEmail, "11999998502", Role.ROLE_CUSTOMER);
        String outsider = bearerFor("invite-outsider@example.test", "11999998503", Role.ROLE_CUSTOMER);
        UUID userId = users.findByEmail(recipientEmail).orElseThrow().getId();
        UUID orgId = organizationFor(users.findByEmail(ownerEmail).orElseThrow().getId(), "Organização com convites");
        String org = "/v1/api/organizations/" + orgId;
        String issue = org + "/invitations";
        String accept = "/v1/api/organizations/invitations/accept";
        String invite = json.createObjectNode().put("email", recipientEmail).put("role", "ADMIN").toString();
        expectError(mvc.perform(post(issue).header(HttpHeaders.AUTHORIZATION, outsider)
                .contentType(MediaType.APPLICATION_JSON).content(invite)), 403, issue);
        expectError(mvc.perform(put(org + "/members/" + userId).header(HttpHeaders.AUTHORIZATION, owner)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"role":"ADMIN"}
                        """)), 404, org + "/members/" + userId);
        String expired = createInvite(issue, owner, invite);
        transactions.executeWithoutResult(transaction -> entityManager.createQuery("""
                UPDATE OrganizationInvitationJpaEntity SET expiresAt = :now WHERE organizationId = :id
                """).setParameter("now", Instant.now().minusSeconds(1)).setParameter("id", orgId).executeUpdate());
        expectError(mvc.perform(post(accept).header(HttpHeaders.AUTHORIZATION, recipient)
                .contentType(MediaType.APPLICATION_JSON).content(expired)), 409, accept);

        String superseded = createInvite(issue, owner, invite);
        String valid = createInvite(issue, owner, invite);
        expectError(mvc.perform(post(accept).header(HttpHeaders.AUTHORIZATION, recipient)
                .contentType(MediaType.APPLICATION_JSON).content(superseded)), 409, accept);
        expectError(mvc.perform(post(accept).contentType(MediaType.APPLICATION_JSON).content(valid)), 401, accept);
        expectError(mvc.perform(post(accept).header(HttpHeaders.AUTHORIZATION, outsider)
                .contentType(MediaType.APPLICATION_JSON).content(valid)), 403, accept);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> mvc.perform(post(accept).header(HttpHeaders.AUTHORIZATION, recipient)
                    .contentType(MediaType.APPLICATION_JSON).content(valid)).andReturn().getResponse().getStatus());
            var second = executor.submit(() -> mvc.perform(post(accept).header(HttpHeaders.AUTHORIZATION, recipient)
                    .contentType(MediaType.APPLICATION_JSON).content(valid)).andReturn().getResponse().getStatus());
            assertThat(List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(200, 409);
        }
        mvc.perform(get(org + "/members").header(HttpHeaders.AUTHORIZATION, recipient))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
        expectError(mvc.perform(post(issue).header(HttpHeaders.AUTHORIZATION, owner)
                .contentType(MediaType.APPLICATION_JSON).content(invite)), 409, issue);
        mvc.perform(delete(org + "/members/" + userId).header(HttpHeaders.AUTHORIZATION, owner)).andExpect(status().isNoContent());
        expectError(mvc.perform(get(org + "/members").header(HttpHeaders.AUTHORIZATION, recipient)), 403, org + "/members");
        expectError(mvc.perform(post(accept).header(HttpHeaders.AUTHORIZATION, recipient)
                .contentType(MediaType.APPLICATION_JSON).content(valid)), 409, accept);
    }

    private String createInvite(String path, String owner, String request) throws Exception {
        var reply = mvc.perform(post(path).header(HttpHeaders.AUTHORIZATION, owner)
                .contentType(MediaType.APPLICATION_JSON).content(request)).andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andReturn().getResponse().getContentAsString();
        return json.createObjectNode().put("token", json.readTree(reply).get("url").asText().split("#", 2)[1]).toString();
    }

    private UUID organizationFor(UUID ownerId, String name) {
        UUID id = organizations.saveAndFlush(new OrganizationJpaEntity(name, OrganizationType.PF, null)).getId();
        organizationMembers.saveAndFlush(new OrganizationMemberJpaEntity(id, ownerId, OrganizationMemberRole.OWNER));
        return id;
    }

    private String eventWithReferences(String event, String suffix) {
        CategoryJpaEntity category = new CategoryJpaEntity();
        category.setName("Autorização" + suffix);
        category.setSlug("autorizacao" + suffix);
        AddressJpaEntity address = new AddressJpaEntity();
        address.setStreet("Rua de teste");
        address.setNumber("1");
        address.setDistrict("Centro");
        address.setCity("São Paulo");
        address.setState("SP");
        address.setZipCode("01000-000");
        VenueJpaEntity venue = new VenueJpaEntity();
        venue.setName("Auditório de teste");
        venue.setSlug("auditorio-de-teste" + suffix);
        venue.setCapacity(100);
        venue.setAddress(address);
        return event.replace("00000000-0000-0000-0000-000000000001", categories.save(category).getId().toString())
                .replace("00000000-0000-0000-0000-000000000002", venues.save(venue).getId().toString());
    }

    private String bearerFor(String email, String phone, Role role) {
        User user = new User();
        user.setName("Test user");
        user.setEmail(email);
        user.setPassword("test-hash");
        user.setPhone(phone);
        user.setRole(role);
        return "Bearer " + jwtService.generateToken(new CustomUserDetails(users.save(user)));
    }

    private ResultActions expectError(ResultActions response, int code, String path) throws Exception {
        return response.andExpect(status().is(code))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.timestamp").isString())
                .andExpect(jsonPath("$.status").value(code))
                .andExpect(jsonPath("$.error").isString())
                .andExpect(jsonPath("$.message").isString())
                .andExpect(jsonPath("$.path").value(path))
                .andExpect(jsonPath("$.violations").isArray());
    }
}
