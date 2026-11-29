package com.resolum.alivia.operations;

import com.resolum.alivia.operations.application.internal.outboundservices.acl.ExternalSubscriptionsService;
import com.resolum.alivia.subscriptions.application.acl.SubscriptionsContextFacadeImpl;
import com.resolum.alivia.subscriptions.domain.model.aggregates.Subscription;
import com.resolum.alivia.subscriptions.infrastructure.persistence.jpa.repositories.SubscriptionRepository;
import com.resolum.alivia.subscriptions.interfaces.acl.SubscriptionsContextFacade.InstallationContext;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The person and the business an installation belongs to, read from the subscription of its draft. */
class InstallationContextAclTest {

    private final SubscriptionRepository subscriptions = mock(SubscriptionRepository.class);
    private final ExternalSubscriptionsService service = new ExternalSubscriptionsService(
            new SubscriptionsContextFacadeImpl(null, subscriptions, null, Clock.systemUTC()));

    private static Subscription subscription(Long assistedPersonId, Long businessId) {
        var subscription = mock(Subscription.class);
        when(subscription.getAssistedPersonId()).thenReturn(assistedPersonId);
        when(subscription.getBusinessId()).thenReturn(businessId);
        return subscription;
    }

    @Test
    void the_context_comes_from_the_subscription_of_the_draft() {
        var complete = subscription(5L, 9L);
        when(subscriptions.findFirstByDraftId("d1")).thenReturn(Optional.of(complete));

        assertThat(service.fetchInstallationContext(" d1 ")).contains(new InstallationContext(5L, 9L));
    }

    @Test
    void an_incomplete_or_missing_subscription_gives_no_context() {
        var withoutPerson = subscription(null, 9L);
        var withoutBusiness = subscription(5L, null);
        when(subscriptions.findFirstByDraftId("d2")).thenReturn(Optional.of(withoutPerson));
        when(subscriptions.findFirstByDraftId("d3")).thenReturn(Optional.of(withoutBusiness));
        when(subscriptions.findFirstByDraftId("d4")).thenReturn(Optional.empty());

        assertThat(service.fetchInstallationContext("d2")).isEmpty();
        assertThat(service.fetchInstallationContext("d3")).isEmpty();
        assertThat(service.fetchInstallationContext("d4")).isEmpty();
        assertThat(service.fetchInstallationContext(" ")).isEmpty();
        assertThat(service.fetchInstallationContext(null)).isEmpty();
    }
}
