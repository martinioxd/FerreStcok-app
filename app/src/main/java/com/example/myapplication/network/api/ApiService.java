package com.example.myapplication.network.api;

import com.example.myapplication.network.model.HealthResponse;
import com.example.myapplication.network.model.FinancialReportResponse;

import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.http.GET;
import retrofit2.http.Path;

/**
 * API Service simplificada para modo Offline-First.
 * <p>
 * Las llamadas HTTP al backend de Render han sido eliminadas.
 * La aplicación gestiona pagos Khipu mediante deep links y persiste
 * todo el estado en Room (base local) con Firebase persistence para modo offline.
 * </p>
 */
public interface ApiService {

    @GET("health")
    Call<HealthResponse> getHealth();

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
}