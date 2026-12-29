package com.example.myapplication.data.payment.adapters;

import com.example.myapplication.data.payment.PaymentEvent;
import com.example.myapplication.data.payment.PaymentEventReceiver;

public class WebhookApiPaymentReceiver implements PaymentEventReceiver {

    @Override
    public void process(PaymentEvent event) {
        throw new IllegalStateException(
                "Webhook/API payment receiver not configured");
    }
}
