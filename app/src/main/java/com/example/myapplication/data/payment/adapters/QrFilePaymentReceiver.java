package com.example.myapplication.data.payment.adapters;

import com.example.myapplication.data.payment.PaymentEvent;
import com.example.myapplication.data.payment.PaymentEventReceiver;

public class QrFilePaymentReceiver implements PaymentEventReceiver {

    @Override
    public void process(PaymentEvent event) {
        throw new IllegalStateException(
                "QR/file payment receiver not configured");
    }
}
