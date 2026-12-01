package com.batchbeam.api.billing;

import com.batchbeam.api.config.StripeProperties;
import com.stripe.exception.StripeException;
import com.stripe.model.checkout.Session;
import com.stripe.param.checkout.SessionCreateParams;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class BillingServiceTest {

    private static final String ORIGIN = "https://batchbeam.com";

    @Test
    void shouldEnableManagedPaymentsWhenFlagIsOn() throws StripeException {
        var captured = createCheckout(new StripeProperties("sk", "price_m", "price_y", true));

        assertThat(captured.getManagedPayments()).isNotNull();
        assertThat(captured.getManagedPayments().getEnabled()).isTrue();
    }

    @Test
    void shouldNotSendManagedPaymentsWhenFlagIsOff() throws StripeException {
        var captured = createCheckout(new StripeProperties("sk", "price_m", "price_y", false));

        assertThat(captured.getManagedPayments()).isNull();
    }

    private SessionCreateParams createCheckout(StripeProperties props) throws StripeException {
        var service = new BillingService(props);
        var session = mock(Session.class);
        when(session.getUrl()).thenReturn("https://checkout.stripe.com/test");

        try (MockedStatic<Session> mocked = mockStatic(Session.class)) {
            mocked.when(() -> Session.create(any(SessionCreateParams.class))).thenReturn(session);

            service.createCheckoutSession(UUID.randomUUID(), false, ORIGIN);

            var captor = ArgumentCaptor.forClass(SessionCreateParams.class);
            mocked.verify(() -> Session.create(captor.capture()));
            return captor.getValue();
        }
    }
}
