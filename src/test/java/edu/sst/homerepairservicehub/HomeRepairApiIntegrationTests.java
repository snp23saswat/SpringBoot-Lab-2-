package edu.sst.homerepairservicehub;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import edu.sst.homerepairservicehub.entity.QuoteStatus;
import edu.sst.homerepairservicehub.repository.BookingRepository;
import edu.sst.homerepairservicehub.repository.NotificationRepository;
import edu.sst.homerepairservicehub.repository.QuoteRepository;
import edu.sst.homerepairservicehub.repository.RepairRequestRepository;
import edu.sst.homerepairservicehub.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest(classes = HomeRepairServiceHubApplication.class)
@AutoConfigureMockMvc
class HomeRepairApiIntegrationTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private NotificationRepository notificationRepository;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private QuoteRepository quoteRepository;

    @Autowired
    private RepairRequestRepository repairRequestRepository;

    @Autowired
    private UserRepository userRepository;

    @BeforeEach
    void cleanDatabase() {
        notificationRepository.deleteAll();
        bookingRepository.deleteAll();
        quoteRepository.deleteAll();
        repairRequestRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void endToEndPlumbingFlowWorksWithAddressPrivacyAndNotifications() throws Exception {
        String customerToken = registerUser("Alice Homeowner", "alice@example.test", "CUSTOMER");
        String provider1Token = registerUser("Bob Plumbing", "bob@example.test", "PROVIDER");
        String provider2Token = registerUser("Carol Pipeworks", "carol@example.test", "PROVIDER");

        // Customer creates plumbing request
        Long requestId = createRepairRequest(
                customerToken,
                "Leaking kitchen sink",
                "Water dripping from P-trap",
                "plumbing",
                "Indiranagar",
                "42 12th Main Rd, Indiranagar",
                "2026-12-28"
        );

        // Customer uploads photo
        MockMultipartFile photo = new MockMultipartFile(
                "file",
                "sink.png",
                "image/png",
                "fake-png-content".getBytes(StandardCharsets.UTF_8)
        );
        mockMvc.perform(multipart("/api/requests/{id}/photo", requestId)
                        .file(photo)
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.photoUrl").value(Matchers.startsWith("/api/requests/" + requestId + "/photo/")));

        // Provider filters open requests by category & area; exactAddress must be hidden (null)
        mockMvc.perform(get("/api/requests")
                        .param("category", "PLUMBING")
                        .param("area", "indiranagar")
                        .header("Authorization", "Bearer " + provider1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(requestId))
                .andExpect(jsonPath("$[0].exactAddress").value(Matchers.nullValue()));

        // Both providers submit quotes
        Long quote1Id = submitQuote(provider1Token, requestId, "120.00", "2026-12-28", "Includes gasket");
        Long quote2Id = submitQuote(provider2Token, requestId, "145.00", "2026-12-29", "Full assembly");

        // Provider cannot submit a second active quote on the same request -> 409
        mockMvc.perform(post("/api/requests/{id}/quotes", requestId)
                        .header("Authorization", "Bearer " + provider1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "price": 110.00,
                                  "proposedDate": "2026-12-28"
                                }
                                """))
                .andExpect(status().isConflict());

        // Customer compares quotes on their own request
        mockMvc.perform(get("/api/requests/{id}/quotes", requestId)
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));

        // Provider cannot view all quotes for the request -> 403
        mockMvc.perform(get("/api/requests/{id}/quotes", requestId)
                        .header("Authorization", "Bearer " + provider1Token))
                .andExpect(status().isForbidden());

        // Customer accepts quote 1
        MvcResult acceptResult = mockMvc.perform(post("/api/quotes/{quoteId}/accept", quote1Id)
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.agreedPrice").value(120.00))
                .andExpect(jsonPath("$.agreedDate").value("2026-12-28"))
                .andExpect(jsonPath("$.status").value("SCHEDULED"))
                .andExpect(jsonPath("$.exactAddress").value("42 12th Main Rd, Indiranagar"))
                .andReturn();

        Long bookingId = ((Number) JsonPath.read(acceptResult.getResponse().getContentAsString(), "$.id")).longValue();

        // Competing quote is closed (REJECTED)
        assertThat(quoteRepository.findById(quote2Id).orElseThrow().getStatus()).isEqualTo(QuoteStatus.REJECTED);

        // Winning provider sees exactAddress; losing provider does NOT
        mockMvc.perform(get("/api/requests/{id}", requestId)
                        .header("Authorization", "Bearer " + provider1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.exactAddress").value("42 12th Main Rd, Indiranagar"));

        mockMvc.perform(get("/api/requests/{id}", requestId)
                        .header("Authorization", "Bearer " + provider2Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.exactAddress").value(Matchers.nullValue()));

        // Further quotes on closed request are rejected -> 409
        String provider3Token = registerUser("Dave Fixit", "dave@example.test", "PROVIDER");
        mockMvc.perform(post("/api/requests/{id}/quotes", requestId)
                        .header("Authorization", "Bearer " + provider3Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "price": 99.00,
                                  "proposedDate": "2026-12-30"
                                }
                                """))
                .andExpect(status().isConflict());

        // Winning provider received QUOTE_ACCEPTED notification
        mockMvc.perform(get("/api/notifications")
                        .header("Authorization", "Bearer " + provider1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].type").value("QUOTE_ACCEPTED"));

        // Winning provider starts and completes booking
        mockMvc.perform(post("/api/bookings/{id}/start", bookingId)
                        .header("Authorization", "Bearer " + provider1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"));

        mockMvc.perform(post("/api/bookings/{id}/complete", bookingId)
                        .header("Authorization", "Bearer " + provider1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        // Customer received BOOKING_STARTED and BOOKING_COMPLETED notifications
        MvcResult notifResult = mockMvc.perform(get("/api/notifications")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andReturn();

        Long firstNotifId = ((Number) JsonPath.read(notifResult.getResponse().getContentAsString(), "$[0].id"))
                .longValue();
        mockMvc.perform(patch("/api/notifications/{id}/read", firstNotifId)
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.read").value(true));
    }

    @Test
    void concurrentQuoteAcceptanceAllowsOnlyOneBookingAndProtectsAddressAndBooking() throws Exception {
        String customerToken = registerUser("Alice Homeowner", "alice@example.test", "CUSTOMER");
        String provider1Token = registerUser("Bob Plumbing", "bob@example.test", "PROVIDER");
        String provider2Token = registerUser("Carol Pipeworks", "carol@example.test", "PROVIDER");

        Long requestId = createRepairRequest(
                customerToken,
                "Burst pipe under bathroom sink",
                "Need urgent shutoff valve replacement",
                "plumbing",
                "Koramangala",
                "108 5th Block, Koramangala",
                "2026-12-28"
        );

        Long quote1Id = submitQuote(provider1Token, requestId, "150.00", "2026-12-28", "Same-day fix");
        Long quote2Id = submitQuote(provider2Token, requestId, "160.00", "2026-12-28", "Includes brass valve");

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        Callable<Integer> acceptQuote1 = () -> {
            ready.countDown();
            start.await();
            return mockMvc.perform(post("/api/quotes/{quoteId}/accept", quote1Id)
                            .header("Authorization", "Bearer " + customerToken))
                    .andReturn()
                    .getResponse()
                    .getStatus();
        };

        Callable<Integer> acceptQuote2 = () -> {
            ready.countDown();
            start.await();
            return mockMvc.perform(post("/api/quotes/{quoteId}/accept", quote2Id)
                            .header("Authorization", "Bearer " + customerToken))
                    .andReturn()
                    .getResponse()
                    .getStatus();
        };

        Future<Integer> future1 = executor.submit(acceptQuote1);
        Future<Integer> future2 = executor.submit(acceptQuote2);

        ready.await();
        start.countDown();

        int status1 = future1.get();
        int status2 = future2.get();
        executor.shutdown();

        assertThat(List.of(status1, status2)).containsExactlyInAnyOrder(201, 409);
        assertThat(bookingRepository.count()).isEqualTo(1);

        var booking = bookingRepository.findAll().get(0);
        String winningProviderEmail = userRepository.findById(booking.getProvider().getId())
                .orElseThrow()
                .getEmail();
        String losingProviderToken = winningProviderEmail.equals("bob@example.test")
                ? provider2Token
                : provider1Token;
        Long competingQuoteId = booking.getQuote().getId().equals(quote1Id) ? quote2Id : quote1Id;

        assertThat(quoteRepository.findById(competingQuoteId).orElseThrow().getStatus())
                .isEqualTo(QuoteStatus.REJECTED);

        // Losing provider cannot see exactAddress
        mockMvc.perform(get("/api/requests/{id}", requestId)
                        .header("Authorization", "Bearer " + losingProviderToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.exactAddress").value(Matchers.nullValue()));

        // Losing provider cannot view or update the booking -> 403
        mockMvc.perform(get("/api/bookings/{id}", booking.getId())
                        .header("Authorization", "Bearer " + losingProviderToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/bookings/{id}/start", booking.getId())
                        .header("Authorization", "Bearer " + losingProviderToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void withdrawQuoteCancelRequestAndValidationRulesAreEnforced() throws Exception {
        // Unauthenticated access -> 401
        mockMvc.perform(get("/api/requests"))
                .andExpect(status().isUnauthorized());

        String customerToken = registerUser("Alice Homeowner", "alice@example.test", "CUSTOMER");
        String providerToken = registerUser("Bob Plumbing", "bob@example.test", "PROVIDER");

        // Invalid request payload -> 400
        mockMvc.perform(post("/api/requests")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"\",\"category\":\"plumbing\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors").exists());

        Long requestId = createRepairRequest(
                customerToken,
                "Shower mixer repair",
                "Low hot water pressure",
                "plumbing",
                "HSR Layout",
                "22 Sector 2, HSR Layout",
                "2026-12-30"
        );

        Long quoteId = submitQuote(providerToken, requestId, "90.00", "2026-12-30", "Standard check");

        // Provider withdraws pending quote
        mockMvc.perform(post("/api/quotes/{quoteId}/withdraw", quoteId)
                        .header("Authorization", "Bearer " + providerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("WITHDRAWN"));

        // Customer cannot accept a withdrawn quote -> 409
        mockMvc.perform(post("/api/quotes/{quoteId}/accept", quoteId)
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isConflict());

        // Customer cancels open request
        mockMvc.perform(post("/api/requests/{id}/cancel", requestId)
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    private String registerUser(String name, String email, String role) throws Exception {
        String body = """
                {
                  "name": "%s",
                  "email": "%s",
                  "password": "password123",
                  "role": "%s"
                }
                """.formatted(name, email, role);

        MvcResult result = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();

        return JsonPath.read(result.getResponse().getContentAsString(), "$.token");
    }

    private Long createRepairRequest(
            String token,
            String title,
            String description,
            String category,
            String area,
            String exactAddress,
            String preferredDate
    ) throws Exception {
        String body = """
                {
                  "title": "%s",
                  "description": "%s",
                  "category": "%s",
                  "area": "%s",
                  "exactAddress": "%s",
                  "preferredDate": "%s"
                }
                """.formatted(title, description, category, area, exactAddress, preferredDate);

        MvcResult result = mockMvc.perform(post("/api/requests")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();

        Number id = JsonPath.read(result.getResponse().getContentAsString(), "$.id");
        return id.longValue();
    }

    private Long submitQuote(
            String token,
            Long requestId,
            String price,
            String proposedDate,
            String notes
    ) throws Exception {
        String body = """
                {
                  "price": %s,
                  "proposedDate": "%s",
                  "notes": "%s"
                }
                """.formatted(price, proposedDate, notes);

        MvcResult result = mockMvc.perform(post("/api/requests/{id}/quotes", requestId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();

        Number id = JsonPath.read(result.getResponse().getContentAsString(), "$.id");
        return id.longValue();
    }
}
