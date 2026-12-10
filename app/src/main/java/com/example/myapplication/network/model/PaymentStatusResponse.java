package com.example.myapplication.network.model;

import com.google.gson.annotations.SerializedName;

public class PaymentStatusResponse {
    @SerializedName("transaction_id")
    public String transactionId;

    public int amount;
    public String subject;
    public String status;
}
