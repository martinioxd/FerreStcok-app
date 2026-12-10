package com.example.myapplication.data.remote;

import android.util.Log;

import com.example.myapplication.BuildConfig;
import com.example.myapplication.data.remote.api.OpenFoodFactsApi;

import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.logging.HttpLoggingInterceptor;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

/**
 * Singleton que provee la instancia configurada de Retrofit.
 *
 * Configuración:
 * - Catálogos: Open Food Facts, Open Products Facts y Open Beauty Facts
 * - Timeouts:    30s conexión / 30s lectura / 15s escritura
 * - Interceptor: Cabecera User-Agent personalizada (requerida por OFF)
 * - Logging:     Activo solo en modo DEBUG (HttpLoggingInterceptor)
 * - Converter:   Gson para deserialización automática de JSON
 *
 * Uso desde el repositorio:
 * <pre>
 *   OpenFoodFactsApi api = RetrofitClient.getInstance().getOpenFoodFactsApi();
 * </pre>
 */
public class RetrofitClient {

    private static final String TAG = "RetrofitClient";

    private static final String FOOD_FACTS_URL = "https://world.openfoodfacts.org/";
    private static final String PRODUCTS_FACTS_URL = "https://world.openproductsfacts.org/";
    private static final String BEAUTY_FACTS_URL = "https://world.openbeautyfacts.org/";

    /**
     * User-Agent requerido por la política de uso de Open Food Facts.
     * Formato recomendado: "AppName - Platform - Version - Contact"
     */
    private static final String USER_AGENT =
            "InventoryApp-Android - University Project - v1.0 - contacto@universidad.edu";

    // ─── Timeouts ────────────────────────────────────────────────────────────────
    private static final long TIMEOUT_CONNECT_SECONDS = 30L;
    private static final long TIMEOUT_READ_SECONDS    = 30L;
    private static final long TIMEOUT_WRITE_SECONDS   = 15L;

    // ─── Instancia Singleton ─────────────────────────────────────────────────────
    private static volatile RetrofitClient instance;

    private final OpenFoodFactsApi openFoodFactsApi;
    private final OpenFoodFactsApi openProductsFactsApi;
    private final OpenFoodFactsApi openBeautyFactsApi;

    // ─── Constructor Privado ─────────────────────────────────────────────────────

    private RetrofitClient() {
        // 1. Interceptor de logging (solo para depuración)
        HttpLoggingInterceptor loggingInterceptor = new HttpLoggingInterceptor(
            message -> Log.d(TAG, message)
        );
        loggingInterceptor.setLevel(
                BuildConfig.DEBUG
                        ? HttpLoggingInterceptor.Level.BASIC
                        : HttpLoggingInterceptor.Level.NONE
        );

        // 2. Cliente OkHttp con timeouts y cabeceras personalizadas
        OkHttpClient okHttpClient = new OkHttpClient.Builder()
                .connectTimeout(TIMEOUT_CONNECT_SECONDS, TimeUnit.SECONDS)
                .readTimeout(TIMEOUT_READ_SECONDS, TimeUnit.SECONDS)
                .writeTimeout(TIMEOUT_WRITE_SECONDS, TimeUnit.SECONDS)
                // Cabecera User-Agent requerida por la API de Open Food Facts
                .addInterceptor(chain -> {
                    Request original = chain.request();
                    Request withUserAgent = original.newBuilder()
                            .header("User-Agent", USER_AGENT)
                            .build();
                    return chain.proceed(withUserAgent);
                })
                // Logging al final de la cadena para que registre la petición modificada
                .addInterceptor(loggingInterceptor)
                .build();

        openFoodFactsApi = createApi(okHttpClient, FOOD_FACTS_URL);
        openProductsFactsApi = createApi(okHttpClient, PRODUCTS_FACTS_URL);
        openBeautyFactsApi = createApi(okHttpClient, BEAUTY_FACTS_URL);
    }

    private OpenFoodFactsApi createApi(OkHttpClient client, String baseUrl) {
        return new Retrofit.Builder()
                .baseUrl(baseUrl)
                .client(client)
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create(OpenFoodFactsApi.class);
    }

    // ─── Acceso Singleton ────────────────────────────────────────────────────────

    /**
     * Obtiene la instancia única del cliente Retrofit.
     * Thread-safe con doble verificación.
     */
    public static RetrofitClient getInstance() {
        if (instance == null) {
            synchronized (RetrofitClient.class) {
                if (instance == null) {
                    instance = new RetrofitClient();
                }
            }
        }
        return instance;
    }

    // ─── API Pública ─────────────────────────────────────────────────────────────

    /**
     * Devuelve la implementación lista para usar de la API de Open Food Facts.
     *
     * @return Instancia de {@link OpenFoodFactsApi}.
     */
    public OpenFoodFactsApi getOpenFoodFactsApi() {
        return openFoodFactsApi;
    }

    public OpenFoodFactsApi getOpenProductsFactsApi() {
        return openProductsFactsApi;
    }

    public OpenFoodFactsApi getOpenBeautyFactsApi() {
        return openBeautyFactsApi;
    }
}
