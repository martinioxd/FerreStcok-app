package com.example.myapplication.data.payment;

public interface PaymentEventReceiver {
    void process(PaymentEvent event);
}
