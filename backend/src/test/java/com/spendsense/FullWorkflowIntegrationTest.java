package com.spendsense;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class FullWorkflowIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;

    private String registerUser(String email, String name) throws Exception {
        String body = """
                {
                  "fullName": "%s",
                  "email": "%s",
                  "password": "StrongPassword123!",
                  "userRole": "STUDENT",
                  "monthlyIncomeGoal": 15000,
                  "monthlyBudgetLimit": 4000
                }
                """.formatted(name, email);
        MvcResult res = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("token").asText();
    }

    @Test
    void fullEndToEndWorkflowAcrossAllModules() throws Exception {
        String token = registerUser("rohan.k@example.com", "Rohan Kulkarni");
        String today = LocalDate.now().toString();
        String lastMonth = LocalDate.now().minusMonths(1).toString();

        // 1. Add Income & Expenses (including recurring Netflix charges and impulse shopping)
        mockMvc.perform(post("/api/transactions")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "type": "INCOME",
                                  "categoryName": "Salary / Allowance",
                                  "amount": 15000,
                                  "merchant": "Monthly Allowance",
                                  "transactionDate": "%s"
                                }
                                """.formatted(today)))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/transactions")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "type": "EXPENSE",
                                  "categoryName": "Food",
                                  "amount": 1200,
                                  "merchant": "Swiggy",
                                  "transactionDate": "%s",
                                  "emotionTag": "NEED"
                                }
                                """.formatted(today)))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/transactions")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "type": "EXPENSE",
                                  "categoryName": "Shopping",
                                  "amount": 3500,
                                  "merchant": "Myntra",
                                  "transactionDate": "%s",
                                  "emotionTag": "IMPULSE"
                                }
                                """.formatted(today)))
                .andExpect(status().isCreated());

        // Recurring Netflix charges across 2 dates
        for (String d : new String[]{lastMonth, today}) {
            mockMvc.perform(post("/api/transactions")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "type": "EXPENSE",
                                      "categoryName": "Entertainment",
                                      "amount": 199,
                                      "merchant": "Netflix",
                                      "transactionDate": "%s",
                                      "recurring": true
                                    }
                                    """.formatted(d)))
                    .andExpect(status().isCreated());
        }

        // 2. Dashboard Overview reflects real DB totals (15000 income, 4899 expenses -> 10101 remaining, budget exceeded > 4000)
        mockMvc.perform(get("/api/dashboard/overview")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.monthlyIncome").value(15000))
                .andExpect(jsonPath("$.monthlyExpenses").value(4899))
                .andExpect(jsonPath("$.remainingBalance").value(10101))
                .andExpect(jsonPath("$.budgetProgress.exceeded").value(true));

        // 3. Receipt Scanner: Scan does NOT save automatically; Confirm DOES save
        MvcResult scanRes = mockMvc.perform(multipart("/api/receipts/scan")
                        .param("ocrText", "CAFE COFFEE DAY\nDate: " + today + "\nCappuccino 240.00\nGrand Total: Rs. 240.00")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amount").value(240.00))
                .andExpect(jsonPath("$.category").value("Food"))
                .andReturn();
        assertThat(scanRes.getResponse().getContentAsString()).contains("CAFE COFFEE DAY");

        // Confirm receipt -> should increase monthlyExpenses from 4899 to 5139
        mockMvc.perform(post("/api/receipts/confirm")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "merchant": "Cafe Coffee Day",
                                  "amount": 240,
                                  "transactionDate": "%s",
                                  "categoryName": "Food",
                                  "description": "Coffee",
                                  "emotionTag": "WANT"
                                }
                                """.formatted(today)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.receiptScanned").value(true));

        // 4. AI Chatbot & Future Expense Predictor grounded in real data
        MvcResult chatRes = mockMvc.perform(post("/api/ai/chat")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\": \"How much did I spend on food?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groundedInUserData").value(true))
                .andReturn();
        assertThat(chatRes.getResponse().getContentAsString()).contains("1,440");

        mockMvc.perform(get("/api/ai/predict")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.highestSpendingCategory").value("Shopping"))
                .andExpect(jsonPath("$.disclaimer").isNotEmpty())
                .andExpect(jsonPath("$.comparisonSeries.length()").value(4));

        // 5. Savings Goal + Contribute + Suggestions
        MvcResult goalRes = mockMvc.perform(post("/api/savings")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "New Headset",
                                  "targetAmount": 5000,
                                  "currentAmount": 2000,
                                  "targetDate": "%s"
                                }
                                """.formatted(LocalDate.now().plusMonths(1))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.remainingAmount").value(3000))
                .andReturn();
        long goalId = objectMapper.readTree(goalRes.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(post("/api/savings/" + goalId + "/contribute")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 1000}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentAmount").value(3000));

        // 6. Subscription Leak Detector & Confirm
        MvcResult subsRes = mockMvc.perform(get("/api/subscriptions")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subscriptions.length()").value(1))
                .andReturn();
        long subId = objectMapper.readTree(subsRes.getResponse().getContentAsString())
                .get("subscriptions").get(0).get("id").asLong();

        mockMvc.perform(put("/api/subscriptions/" + subId + "/status")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"CONFIRMED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));

        // 7. Emotional Spending Insights
        mockMvc.perform(get("/api/insights/emotional")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.impulseCount").value(1))
                .andExpect(jsonPath("$.topImpulseCategory").value("Shopping"));

        // 8. Group Expense Splitter: 3 members, Rohan pays 900 -> Aman owes Rohan 300, Sara owes Rohan 300
        MvcResult grpRes = mockMvc.perform(post("/api/groups")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Hostel Dinner",
                                  "description": "Weekend outing",
                                  "initialMembers": ["Aman", "Sara"]
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode grpJson = objectMapper.readTree(grpRes.getResponse().getContentAsString());
        long groupId = grpJson.get("id").asLong();
        long m1 = grpJson.get("members").get(0).get("id").asLong();
        long m2 = grpJson.get("members").get(1).get("id").asLong();
        long m3 = grpJson.get("members").get(2).get("id").asLong();

        mockMvc.perform(post("/api/groups/" + groupId + "/expenses")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Pizza Night",
                                  "amount": 900,
                                  "expenseDate": "%s",
                                  "paidByMemberId": %d,
                                  "participantMemberIds": [%d, %d, %d],
                                  "settlement": false
                                }
                                """.formatted(today, m1, m1, m2, m3)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.settlements.length()").value(2))
                .andExpect(jsonPath("$.settlements[0].amount").value(300));

        // 9. Financial Health Score & Notifications
        mockMvc.perform(get("/api/insights/health-score")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.factors.length()").value(5))
                .andExpect(jsonPath("$.disclaimer").isNotEmpty());

        MvcResult notifRes = mockMvc.perform(get("/api/notifications")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode notifJson = objectMapper.readTree(notifRes.getResponse().getContentAsString());
        assertThat(notifJson.get("notifications").size()).isGreaterThanOrEqualTo(2);
    }
}
