package com.example.myapplication.network.model;

import com.google.gson.annotations.SerializedName;

public class CreatePaymentResponse {
    @SerializedName("transaction_id")
    public String transactionId;

    @SerializedName("payment_url")
    public String paymentUrl;

    @SerializedName("payment_id")
    public String paymentId;
}
