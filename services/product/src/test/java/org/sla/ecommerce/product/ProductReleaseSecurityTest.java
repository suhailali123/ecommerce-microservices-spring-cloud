package org.sla.ecommerce.product;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import org.sla.ecommerce.security.ResourceServerSecurityConfig;

@WebMvcTest(ProductController.class)
@Import(ResourceServerSecurityConfig.class)
class ProductReleaseSecurityTest {

    private static final String RELEASE_PATH = "/api/v1/products/release";
    private static final String REQUEST_BODY = """
            {
              "reference": "order-release-security-test",
              "items": [{ "productId": 1, "quantity": 1.0 }]
            }
            """;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ProductService productService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void releaseWithoutTokenIsUnauthorized() throws Exception {
        mockMvc.perform(releaseRequest())
                .andExpect(status().isUnauthorized());
    }

    @Test
    void userAndAdminRolesCannotReleaseStock() throws Exception {
        when(jwtDecoder.decode("user-admin-token"))
                .thenReturn(jwtWithRoles("user-admin-token", List.of("user", "admin")));

        mockMvc.perform(releaseRequest().header("Authorization", "Bearer user-admin-token"))
                .andExpect(status().isForbidden());
    }

    @Test
    void stockReleaseRoleCanReleaseStock() throws Exception {
        when(jwtDecoder.decode("stock-release-token"))
                .thenReturn(jwtWithRoles("stock-release-token", List.of("stock-release")));
        doNothing().when(productService).releaseProducts(any(ProductReleaseRequest.class));

        mockMvc.perform(releaseRequest().header("Authorization", "Bearer stock-release-token"))
                .andExpect(status().isOk());

        verify(productService).releaseProducts(any(ProductReleaseRequest.class));
    }

    private MockHttpServletRequestBuilder releaseRequest() {
        return post(RELEASE_PATH)
                .contentType(MediaType.APPLICATION_JSON)
                .content(REQUEST_BODY);
    }

    private Jwt jwtWithRoles(String token, List<String> roles) {
        Instant now = Instant.now();
        return Jwt.withTokenValue(token)
                .header("alg", "none")
                .issuedAt(now)
                .expiresAt(now.plusSeconds(300))
                .claim("realm_access", Map.of("roles", roles))
                .build();
    }
}
