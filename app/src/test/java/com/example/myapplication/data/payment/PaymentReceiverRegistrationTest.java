package com.example.myapplication.data.payment;

import com.example.myapplication.data.payment.adapters.LocalMachinePaymentReceiver;
import com.example.myapplication.data.payment.adapters.QrFilePaymentReceiver;
import com.example.myapplication.data.payment.adapters.WebhookApiPaymentReceiver;

import org.junit.Test;

import java.util.Collections;

import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class PaymentReceiverRegistrationTest {

    @Test
    public void allFutureReceiversImplementSharedContract() {
        assertTrue(new WebhookApiPaymentReceiver() instanceof PaymentEventReceiver);
        assertTrue(new LocalMachinePaymentReceiver() instanceof PaymentEventReceiver);
        assertTrue(new QrFilePaymentReceiver() instanceof PaymentEventReceiver);
    }

    @Test
    public void receiversRemainDisabledUntilConfigured() {
        PaymentEvent event = new PaymentEvent(
                "pay-disabled",
                PaymentEventStatus.CONFIRMED,
                PaymentEventSource.WEBHOOK_API,
                1000L,
                Collections.singletonList(new PaymentEventItem(1, "", 1, 100L)));

        assertThrows(IllegalStateException.class,
                () -> new WebhookApiPaymentReceiver().process(event));
        assertThrows(IllegalStateException.class,
                () -> new LocalMachinePaymentReceiver().process(event));
        assertThrows(IllegalStateException.class,
                () -> new QrFilePaymentReceiver().process(event));
    }
}
