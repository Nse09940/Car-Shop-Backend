package main;

import main.application.port.security.CurrentUserProvider;
import main.domain.order.CustomOrderStatus;
import main.domain.order.StockCarOrder;
import main.domain.order.StockOrderStatus;
import main.infrastructure.repository.InMemoryCustomOrderRepository;
import main.infrastructure.repository.InMemoryStockOrderRepository;
import main.infrastructure.security.KeycloakRealmRoleConverter;
import main.infrastructure.security.OrderAccessEvaluator;
import main.infrastructure.security.SecurityCurrentUserProvider;
import main.infrastructure.security.SecurityRoles;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class SecurityComponentsTest {

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void keycloakRoleConverter_mapsRealmRolesToAuthorities() {
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "none")
                .claim("realm_access", Map.of("roles", List.of("USER", "ADMIN")))
                .build();

        var authorities = new KeycloakRealmRoleConverter().convert(jwt);

        assertNotNull(authorities);
        assertEquals(Set.of("ROLE_USER", "ROLE_ADMIN"),
                authorities.stream().map(authority -> authority.getAuthority()).collect(java.util.stream.Collectors.toSet()));
    }

    @Test
    void currentUserProvider_readsUserIdAndRolesFromSecurityContext() {
        UUID userId = UUID.randomUUID();
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "none")
                .claim("app_user_id", userId.toString())
                .build();
        JwtAuthenticationToken authentication = new JwtAuthenticationToken(
                jwt,
                List.of(new SimpleGrantedAuthority("ROLE_USER"), new SimpleGrantedAuthority("ROLE_MANAGER")));
        SecurityContextHolder.getContext().setAuthentication(authentication);

        SecurityCurrentUserProvider provider = new SecurityCurrentUserProvider();

        assertEquals(userId, provider.currentUserId());
        assertTrue(provider.hasRole(SecurityRoles.USER));
        assertTrue(provider.hasAnyRole(SecurityRoles.ADMIN, SecurityRoles.MANAGER));
        assertFalse(provider.hasRole(SecurityRoles.ADMIN));
    }

    @Test
    void orderAccessEvaluator_honorsOwnerManagerAndWarehouseRules() {
        UUID ownerId = UUID.randomUUID();
        UUID otherUserId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();

        InMemoryStockOrderRepository stockOrderRepository = new InMemoryStockOrderRepository();
        stockOrderRepository.save(new StockCarOrder(
                orderId,
                ownerId,
                UUID.randomUUID(),
                LocalDateTime.now(),
                UUID.randomUUID(),
                StockOrderStatus.CREATED));

        OrderAccessEvaluator evaluator = new OrderAccessEvaluator(
                stockOrderRepository,
                new InMemoryCustomOrderRepository(),
                new StubCurrentUserProvider(ownerId, Set.of(SecurityRoles.USER)));

        assertTrue(evaluator.canAccessStockOrder(orderId));
        assertTrue(evaluator.canChangeStockStatus(orderId, StockOrderStatus.CANCELLED));

        OrderAccessEvaluator otherUserEvaluator = new OrderAccessEvaluator(
                stockOrderRepository,
                new InMemoryCustomOrderRepository(),
                new StubCurrentUserProvider(otherUserId, Set.of(SecurityRoles.USER)));

        assertFalse(otherUserEvaluator.canAccessStockOrder(orderId));
        assertFalse(otherUserEvaluator.canChangeStockStatus(orderId, StockOrderStatus.CANCELLED));

        OrderAccessEvaluator managerEvaluator = new OrderAccessEvaluator(
                stockOrderRepository,
                new InMemoryCustomOrderRepository(),
                new StubCurrentUserProvider(UUID.randomUUID(), Set.of(SecurityRoles.MANAGER)));

        assertTrue(managerEvaluator.canAccessStockOrder(orderId));
        assertTrue(managerEvaluator.canChangeStockStatus(orderId, StockOrderStatus.MANAGER_APPROVED));

        OrderAccessEvaluator warehouseEvaluator = new OrderAccessEvaluator(
                stockOrderRepository,
                new InMemoryCustomOrderRepository(),
                new StubCurrentUserProvider(UUID.randomUUID(), Set.of(SecurityRoles.WAREHOUSE_ADMIN)));

        assertTrue(warehouseEvaluator.canChangeCustomStatus(UUID.randomUUID(), CustomOrderStatus.WAREHOUSE_APPROVED));
        assertFalse(warehouseEvaluator.canChangeCustomStatus(UUID.randomUUID(), CustomOrderStatus.PAID));
    }

    private record StubCurrentUserProvider(UUID currentUserId, Set<String> roles) implements CurrentUserProvider {
        @Override
        public boolean hasRole(String role) {
            return roles.contains(role);
        }

        @Override
        public boolean hasAnyRole(String... roles) {
            for (String role : roles) {
                if (hasRole(role)) {
                    return true;
                }
            }
            return false;
        }
    }
}
