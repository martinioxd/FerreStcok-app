package com.example.myapplication.network.model;

import com.google.gson.annotations.SerializedName;

public class CreatePaymentRequest {
    public final int amount;
    public final String subject;
    @SerializedName("transaction_id")
    public final String transactionId;

    public CreatePaymentRequest(int amount, String subject, String transactionId) {
        this.amount = amount;
        this.subject = subject;
        this.transactionId = transactionId;
    }
}
