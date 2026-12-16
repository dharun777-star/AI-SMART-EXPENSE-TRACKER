package com.spendsense;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TransactionControllerTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;

    private String registerAndGetToken(String email) throws Exception {
        String body = """
                {
                  "fullName": "Test User",
                  "email": "%s",
                  "password": "Password123!"
                }
                """.formatted(email);
        MvcResult res = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("token").asText();
    }

    @Test
    void crudSearchFilterAndUserIsolation() throws Exception {
        String tokenA = registerAndGetToken("usera@example.com");
        String tokenB = registerAndGetToken("userb@example.com");

        // User A creates an expense
        MvcResult createRes = mockMvc.perform(post("/api/transactions")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "type": "EXPENSE",
                                  "categoryName": "Food",
                                  "amount": 350.50,
                                  "merchant": "Udupi Sagar",
                                  "description": "Masala Dosa and Coffee",
                                  "transactionDate": "2026-12-10",
                                  "emotionTag": "NEED",
                                  "recurring": false,
                                  "receiptScanned": false
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.categoryName").value("Food"))
                .andExpect(jsonPath("$.amount").value(350.50))
                .andReturn();

        long txId = objectMapper.readTree(createRes.getResponse().getContentAsString()).get("id").asLong();

        // User B must NOT be able to view, update, or delete User A's transaction
        mockMvc.perform(get("/api/transactions/" + txId)
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/transactions/" + txId)
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isNotFound());

        // User A searches by keyword
        mockMvc.perform(get("/api/transactions?keyword=Udupi&category=Food")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));

        // User A updates amount
        mockMvc.perform(put("/api/transactions/" + txId)
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "type": "EXPENSE",
                                  "categoryName": "Food",
                                  "amount": 400.00,
                                  "merchant": "Udupi Sagar",
                                  "description": "Lunch",
                                  "transactionDate": "2026-12-10",
                                  "emotionTag": "WANT",
                                  "recurring": false,
                                  "receiptScanned": false
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amount").value(400.00));

        // User A deletes
        mockMvc.perform(delete("/api/transactions/" + txId)
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk());
    }
}
