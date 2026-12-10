package com.example.myapplication.network.api;

import com.example.myapplication.network.model.CreatePaymentRequest;
import com.example.myapplication.network.model.CreatePaymentResponse;
import com.example.myapplication.network.model.FinancialReportResponse;
import com.example.myapplication.network.model.HealthResponse;
import com.example.myapplication.network.model.PaymentStatusResponse;

import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.GET;
import retrofit2.http.POST;
import retrofit2.http.Path;
import retrofit2.http.Query;

public interface ApiService {

    @GET("health")
    Call<HealthResponse> getHealth();

    @POST("api/payments/khipu/create")
    Call<CreatePaymentResponse> createKhipuPayment(@Body CreatePaymentRequest request);

    @GET("api/payments/{transactionId}")
    Call<PaymentStatusResponse> getPaymentStatus(
            @Path("transactionId") String transactionId
    );

    @GET("api/reports/summary")
    Call<FinancialReportResponse> getReportSummary(
            @Query("from") String from,
            @Query("to") String to
    );

    @GET("api/reports/export")
    Call<ResponseBody> exportReport(
            @Query("from") String from,
            @Query("to") String to
    );

    @POST("api/sales/{id}/cancel")
    Call<ResponseBody> cancelSale(@Path("id") String transactionId);
}
