package com.example.myapplication.data.remote.api;

import com.example.myapplication.data.remote.model.OpenFoodFactsResponse;

import retrofit2.Call;
import retrofit2.http.GET;
import retrofit2.http.Path;

/**
 * Interfaz Retrofit que define los endpoints de la API de Open Food Facts.
 *
 * URL Base: https://world.openfoodfacts.org/
 *
 * Documentación oficial: https://openfoodfacts.github.io/openfoodfacts-server/api/
 *
 * Uso:
 * <pre>
 *   Call<OpenFoodFactsResponse> call = api.getProductByBarcode("7501055363549");
 *   call.enqueue(new Callback<>() { ... });
 * </pre>
 */
public interface OpenFoodFactsApi {

    /**
     * Obtiene la información de un producto a partir de su código de barras.
     *
     * Endpoint: GET /api/v2/product/{barcode}.json
     *
     * Comportamiento esperado:
     * - HTTP 200 + status=1: Producto encontrado. Leer response.getProduct().
     * - HTTP 200 + status=0: Producto NO encontrado en la base de datos de OFF.
     * - HTTP 404:            Producto no encontrado (algunos endpoints legacy).
     *
     * IMPORTANTE: La app debe manejar tanto status=0 como HTTP 4xx como
     * "producto no encontrado" y permitir al usuario llenar los campos a mano.
     *
     * @param barcode Código de barras del producto (EAN-13, UPC-A, etc.).
     * @return Call de Retrofit con la respuesta completa.
     */
    @GET("api/v2/product/{barcode}.json")
    Call<OpenFoodFactsResponse> getProductByBarcode(@Path("barcode") String barcode);
}
