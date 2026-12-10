package com.example.myapplication.network;

import com.example.myapplication.BuildConfig;
import com.example.myapplication.network.api.ApiService;

import java.net.URI;

import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

public final class RetrofitClient {

    public static final String BASE_URL = BuildConfig.BACKEND_BASE_URL;

    public static ApiService getApiService() {
        return createApiService(BASE_URL);
    }

    public static ApiService getApiService(String baseUrl) {
        return createApiService(baseUrl);
    }

    private static ApiService createApiService(String baseUrl) {
        URI uri = URI.create(baseUrl);
        if (uri.getHost() == null || !"https".equalsIgnoreCase(uri.getScheme())
                || uri.getRawQuery() != null || uri.getRawFragment() != null) {
            throw new IllegalArgumentException(
                    "Configura una URL HTTPS pública para el backend de pagos.");
        }
        String normalized = baseUrl.endsWith("/") ? baseUrl : baseUrl + "/";
        return new Retrofit.Builder()
                .baseUrl(normalized)
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create(ApiService.class);
    }
}
