package com.example.myapplication.data.payment;

import org.junit.Test;

import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class PaymentEventTest {

    @Test
    public void acceptedConfirmedEventKeepsItsData() {
        PaymentEventItem item = new PaymentEventItem(42, "", 3, 1250L);
        PaymentEvent event = new PaymentEvent(
                "payment-123",
                PaymentEventStatus.CONFIRMED,
                PaymentEventSource.WEBHOOK_API,
                1730000000000L,
                Collections.singletonList(item));

        assertEquals("payment-123", event.getExternalPaymentId());
        assertEquals(PaymentEventStatus.CONFIRMED, event.getStatus());
        assertEquals(PaymentEventSource.WEBHOOK_API, event.getSource());
        assertEquals(42, event.getItems().get(0).getProductId());
        assertEquals(3, event.getItems().get(0).getQuantity());
    }

    @Test
    public void rejectsBlankExternalPaymentId() {
        assertThrows(IllegalArgumentException.class, () -> new PaymentEvent(
                " ",
                PaymentEventStatus.CONFIRMED,
                PaymentEventSource.LOCAL_MACHINE,
                1730000000000L,
                Collections.singletonList(new PaymentEventItem(42, "", 1, 1250L))));
    }

    @Test
    public void rejectsNullOrEmptyItems() {
        assertThrows(IllegalArgumentException.class, () -> new PaymentEvent(
                "payment-123",
                PaymentEventStatus.CONFIRMED,
                PaymentEventSource.QR_FILE,
                1730000000000L,
                null));
        assertThrows(IllegalArgumentException.class, () -> new PaymentEvent(
                "payment-123",
                PaymentEventStatus.CONFIRMED,
                PaymentEventSource.QR_FILE,
                1730000000000L,
                Collections.emptyList()));
    }

    @Test
    public void rejectsInvalidQuantity() {
        assertThrows(IllegalArgumentException.class,
                () -> new PaymentEventItem(42, "", 0, 1250L));
        assertThrows(IllegalArgumentException.class,
                () -> new PaymentEventItem(42, "", -2, 1250L));
    }

    @Test
    public void requiresValidSource() {
        assertThrows(IllegalArgumentException.class, () -> new PaymentEvent(
                "payment-123",
                PaymentEventStatus.CONFIRMED,
                null,
                1730000000000L,
                Collections.singletonList(new PaymentEventItem(42, "", 1, 1250L))));
    }

    @Test
    public void failedEventCannotBeAutomaticallyReprocessed() {
        assertTrue(PaymentEventProcessor.shouldIgnoreExistingEvent("FAILED"));
        assertTrue(PaymentEventProcessor.shouldIgnoreExistingEvent("CONFIRMED"));
        assertTrue(PaymentEventProcessor.shouldIgnoreExistingEvent("PROCESSING"));
    }
}
