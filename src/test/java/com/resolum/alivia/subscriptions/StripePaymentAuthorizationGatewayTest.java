package com.resolum.alivia.subscriptions;

import com.resolum.alivia.subscriptions.domain.exceptions.PreauthorizationUnavailable;
import com.resolum.alivia.subscriptions.domain.model.valueobjects.PaymentStatus;
import com.resolum.alivia.subscriptions.domain.model.valueobjects.StripePaymentIntentId;
import com.resolum.alivia.subscriptions.infrastructure.stripe.service.StripePaymentAuthorizationGateway;
import com.stripe.StripeClient;
import com.stripe.exception.ApiException;
import com.stripe.exception.CardException;
import com.stripe.exception.InvalidRequestException;
import com.stripe.model.StripeError;
import com.stripe.model.PaymentIntent;
import com.stripe.net.RequestOptions;
import com.stripe.param.PaymentIntentCreateParams;
import com.stripe.param.PaymentIntentRetrieveParams;
import com.stripe.service.PaymentIntentService;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;

import java.util.UUID;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.*;

class StripePaymentAuthorizationGatewayTest {
    private final StripePaymentAuthorizationGateway gateway = new StripePaymentAuthorizationGateway("sk_test_local");

    @Test void createsManualCaptureIntentWithStableRetryKey() throws Exception {
        var service = mock(PaymentIntentService.class);
        var intent = mock(PaymentIntent.class);
        when(intent.getId()).thenReturn("pi_test");
        when(intent.getStatus()).thenReturn("requires_capture");
        when(intent.getClientSecret()).thenReturn("pi_secret");
        when(service.create(any(PaymentIntentCreateParams.class), any(RequestOptions.class))).thenReturn(intent);
        var key = UUID.randomUUID();

        try (MockedConstruction<StripeClient> ignored = mockConstruction(StripeClient.class,
                (client, context) -> when(client.paymentIntents()).thenReturn(service))) {
            var result = gateway.create("cus_test", "pm_test", 9900L, "PEN", key);
            assertEquals(PaymentStatus.PREAUTHORIZED, result.state());
            assertEquals("pi_secret", result.clientSecret());
        }
        verify(service).create(argThat(params -> params.getAmount() == 9900L
                        && "pen".equals(params.getCurrency())
                        && "cus_test".equals(params.getCustomer())
                        && "pm_test".equals(params.getPaymentMethod())
                        && params.getCaptureMethod() == PaymentIntentCreateParams.CaptureMethod.MANUAL
                        && Boolean.TRUE.equals(params.getConfirm())
                        && params.getOffSession() == null
                        && "contract_preauthorization".equals(params.getMetadata().get("alivia_operation"))),
                argThat(options -> ("preauthorization-" + key).equals(options.getIdempotencyKey())));
    }

    @Test void retrievesProviderStatusCapturesAndCancelsAuthorization() throws Exception {
        var service = mock(PaymentIntentService.class);
        var intent = mock(PaymentIntent.class);
        when(intent.getId()).thenReturn("pi_test");
        when(intent.getStatus()).thenReturn("canceled");
        when(service.retrieve(eq("pi_test"), any(PaymentIntentRetrieveParams.class))).thenReturn(intent);
        try (MockedConstruction<StripeClient> ignored = mockConstruction(StripeClient.class,
                (client, context) -> when(client.paymentIntents()).thenReturn(service))) {
            assertEquals(PaymentStatus.CANCELED, gateway.retrieve(new StripePaymentIntentId("pi_test")).state());
            when(service.capture(eq("pi_test"), any(RequestOptions.class))).thenReturn(intent);
            assertEquals(PaymentStatus.CANCELED, gateway.capture(new StripePaymentIntentId("pi_test")));
            gateway.cancel(new StripePaymentIntentId("pi_test"));
        }
        verify(service).capture(eq("pi_test"), argThat((RequestOptions options) ->
                "capture-pi_test".equals(options.getIdempotencyKey())));
        verify(service).cancel("pi_test");
    }

    @Test void mapsProviderStatesAndCaptureDeadline() throws Exception {
        var service = mock(PaymentIntentService.class);
        var intent = mock(PaymentIntent.class, RETURNS_DEEP_STUBS);
        when(intent.getId()).thenReturn("pi_test");
        when(service.retrieve(eq("pi_test"), any(PaymentIntentRetrieveParams.class))).thenReturn(intent);
        long deadline = Instant.parse("2026-10-30T12:00:00Z").getEpochSecond();
        when(intent.getLatestChargeObject().getPaymentMethodDetails().getCard().getCaptureBefore())
                .thenReturn(deadline);
        try (MockedConstruction<StripeClient> ignored = mockConstruction(StripeClient.class,
                (client, context) -> when(client.paymentIntents()).thenReturn(service))) {
            when(intent.getStatus()).thenReturn("requires_capture", "requires_payment_method", "succeeded", "processing");
            assertEquals(Instant.ofEpochSecond(deadline), gateway.retrieve(new StripePaymentIntentId("pi_test")).captureBefore());
            assertEquals(PaymentStatus.PAYMENT_REJECTED, gateway.retrieve(new StripePaymentIntentId("pi_test")).state());
            assertEquals(PaymentStatus.SUCCEEDED, gateway.retrieve(new StripePaymentIntentId("pi_test")).state());
            assertEquals(PaymentStatus.AWAITING_CONFIRMATION, gateway.retrieve(new StripePaymentIntentId("pi_test")).state());
        }
    }

    @Test void cardDeclineIsDistinguishedFromProviderOutage() throws Exception {
        var service = mock(PaymentIntentService.class);
        when(service.create(any(PaymentIntentCreateParams.class), any(RequestOptions.class)))
                .thenThrow(mock(CardException.class));
        try (MockedConstruction<StripeClient> ignored = mockConstruction(StripeClient.class,
                (client, context) -> when(client.paymentIntents()).thenReturn(service))) {
            assertThrows(com.resolum.alivia.subscriptions.domain.exceptions.PaymentRejected.class,
                    () -> gateway.create("cus", "pm", 100L, "PEN", UUID.randomUUID()));
        }
    }

    @Test void missingConfigurationAndProviderOutageAreReported() throws Exception {
        var unconfigured = new StripePaymentAuthorizationGateway("");
        var id = new StripePaymentIntentId("pi_test");
        assertThrows(PreauthorizationUnavailable.class, () -> unconfigured.create("cus", "pm", 100L, "PEN", UUID.randomUUID()));
        assertThrows(PreauthorizationUnavailable.class, () -> unconfigured.retrieve(id));
        assertThrows(PreauthorizationUnavailable.class, () -> unconfigured.capture(id));
        assertThrows(PreauthorizationUnavailable.class, () -> unconfigured.cancel(id));

        var service = mock(PaymentIntentService.class);
        var outage = new ApiException("provider detail", null, null, 503, null);
        when(service.create(any(PaymentIntentCreateParams.class), any(RequestOptions.class))).thenThrow(outage);
        when(service.retrieve(eq("pi_test"), any(PaymentIntentRetrieveParams.class))).thenThrow(outage);
        when(service.cancel("pi_test")).thenThrow(outage);
        try (MockedConstruction<StripeClient> ignored = mockConstruction(StripeClient.class,
                (client, context) -> when(client.paymentIntents()).thenReturn(service))) {
            assertThrows(PreauthorizationUnavailable.class,
                    () -> gateway.create("cus", "pm", 100L, "PEN", UUID.randomUUID()));
            assertThrows(PreauthorizationUnavailable.class, () -> gateway.retrieve(id));
            assertThrows(PreauthorizationUnavailable.class, () -> gateway.cancel(id));
        }
    }

    @Test void cancelTreatsAlreadyCanceledIntentAsReleased() throws Exception {
        var service = mock(PaymentIntentService.class);
        var failure = unexpectedState("canceled");
        when(service.cancel("pi_test")).thenThrow(failure);
        try (MockedConstruction<StripeClient> ignored = mockConstruction(StripeClient.class,
                (client, context) -> when(client.paymentIntents()).thenReturn(service))) {
            assertDoesNotThrow(() -> gateway.cancel(new StripePaymentIntentId("pi_test")));
        }
    }

    @Test void cancelStillFailsWhenIntentIsInAnotherState() throws Exception {
        var service = mock(PaymentIntentService.class);
        var failure = unexpectedState("succeeded");
        when(service.cancel("pi_test")).thenThrow(failure);
        try (MockedConstruction<StripeClient> ignored = mockConstruction(StripeClient.class,
                (client, context) -> when(client.paymentIntents()).thenReturn(service))) {
            assertThrows(PreauthorizationUnavailable.class, () -> gateway.cancel(new StripePaymentIntentId("pi_test")));
        }
    }

    private static InvalidRequestException unexpectedState(String intentStatus) {
        var intent = mock(PaymentIntent.class);
        when(intent.getStatus()).thenReturn(intentStatus);
        var error = mock(StripeError.class);
        when(error.getPaymentIntent()).thenReturn(intent);
        var exception = new InvalidRequestException("unexpected state", null, "req_test",
                "payment_intent_unexpected_state", 400, null);
        exception.setStripeError(error);
        return exception;
    }
}
