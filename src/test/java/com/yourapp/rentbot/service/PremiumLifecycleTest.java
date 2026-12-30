package com.yourapp.rentbot.service;

import com.yourapp.rentbot.domain.PremiumPaymentRequest;
import com.yourapp.rentbot.domain.UserFilter;
import com.yourapp.rentbot.repo.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static com.yourapp.rentbot.domain.PremiumPaymentRequest.Status.PENDING;
import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest(showSql = false, properties = {
        "spring.config.name=repost-test", "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@Import({PremiumPaymentService.class, PremiumService.class})
class PremiumLifecycleTest {
    @Autowired UserFilterRepo users;
    @Autowired PremiumPaymentService banks;
    @Autowired PremiumService premium;
    @Autowired jakarta.persistence.EntityManager em;

    private UserFilter create(long id) {
        var user = new UserFilter();
        user.setTelegramUserId(id);
        return users.saveAndFlush(user);
    }

    @Test void pendingTransferBlocksEarlierInvoiceAndApprovalExtendsOnce() {
        var user = create(11L);
        create(22L);
        var expiry = Instant.now().plus(3, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);
        user.setPremiumUntil(expiry);
        var invoice = Instant.now().minusSeconds(10);
        assertThat(users.canCheckoutStars(11L, invoice, PENDING)).isTrue();
        var id = banks.open(11L, "PAYPAL").orElseThrow().getId();
        assertThat(banks.submit(22L, id)).isEmpty();
        assertThat(banks.submit(11L, id)).isPresent();
        assertThat(banks.submit(11L, id)).isEmpty();
        assertThat(users.canCheckoutStars(11L, invoice, PENDING)).isFalse();
        assertThat(banks.approve(id)).contains(11L);
        assertThat(banks.approve(id)).isEmpty();
        assertThat(banks.reject(id)).isEmpty();
        em.flush();
        em.clear();
        assertThat(users.findById(11L).orElseThrow().getPremiumUntil()).isEqualTo(expiry.plus(30, ChronoUnit.DAYS));
        assertThat(users.canCheckoutStars(11L, invoice, PENDING)).isFalse();
        assertThat(users.canCheckoutStars(11L, Instant.now().plusSeconds(1), PENDING)).isTrue();
    }

    @Test void previousTransferCannotBeSubmittedAfterActivation() {
        var user = create(11L);
        var id = banks.open(11L, "REVOLUT").orElseThrow().getId();
        premium.activate(user, 30);
        assertThat(banks.submit(11L, id)).isEmpty();
        assertThat(banks.open(11L, "REVOLUT").orElseThrow().getId()).isNotEqualTo(id);
    }

    @Test void abandonedChoicesCannotHideReviewedRequests() {
        create(11L);
        var id = banks.open(11L, "RAIFFEISEN").orElseThrow().getId();
        banks.submit(11L, id);
        banks.reject(id);
        for (int i = 0; i < 21; i++) banks.open(11L, i % 2 == 0 ? "PAYPAL" : "REVOLUT");
        assertThat(banks.recentRequests()).extracting(PremiumPaymentRequest::getId).containsExactly(id);
    }
}
