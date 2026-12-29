package com.example.myapplication.data.payment.adapters;

import com.example.myapplication.data.payment.PaymentEvent;
import com.example.myapplication.data.payment.PaymentEventReceiver;

public class LocalMachinePaymentReceiver implements PaymentEventReceiver {

    @Override
    public void process(PaymentEvent event) {
        throw new IllegalStateException(
                "Local machine payment receiver not configured");
    }
}
