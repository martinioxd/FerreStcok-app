package com.example.myapplication.data.remote.model;

import com.google.gson.annotations.SerializedName;

/**
 * Modelo Gson que mapea la respuesta completa de la API de Open Food Facts.
 *
 * Endpoint: GET https://world.openfoodfacts.org/api/v2/product/{barcode}.json
 *
 * La API devuelve un JSON con esta estructura:
 * {
 *   "status": 1,          <- 1 = encontrado, 0 = no encontrado
 *   "status_verbose": "product found",
 *   "product": { ... }
 * }
 *
 * Solo se mapean los campos que la app necesita, Gson ignora el resto.
 */
public class OpenFoodFactsResponse {

    public OpenFoodFactsResponse() {}

    public OpenFoodFactsResponse(int status, String statusVerbose,
                                 String productName, double price) {
        this.status = status;
        this.statusVerbose = statusVerbose;
        this.product = new Product(productName);
    }

    /**
     * Estado de la respuesta.
     * 1 = producto encontrado.
     * 0 = producto NO encontrado (aunque el HTTP sea 200 OK).
     */
    @SerializedName("status")
    private int status;

    @SerializedName("status_verbose")
    private String statusVerbose;

    /** Objeto con los datos del producto. Null si status == 0. */
    @SerializedName("product")
    private Product product;

    // ─── Getters ─────────────────────────────────────────────────────────────────

    public int getStatus() { return status; }
    public String getStatusVerbose() { return statusVerbose; }
    public Product getProduct() { return product; }

    /** @return true si la API encontró el producto. */
    public boolean isFound() { return status == 1 && product != null; }

    // ─── Clase interna: Product ───────────────────────────────────────────────────

    /**
     * Representa el objeto "product" dentro de la respuesta de Open Food Facts.
     * Contiene los campos relevantes para el formulario de la app.
     */
    public static class Product {
        public Product() {}

        public Product(String productName) {
            this.productName = productName;
        }

        /** Nombre del producto en el idioma predeterminado. */
        @SerializedName("product_name")
        private String productName;

        /** Nombre del producto en inglés (fallback si product_name está vacío). */
        @SerializedName("product_name_en")
        private String productNameEn;

        /** URL de la imagen frontal del producto (resolución completa). */
        @SerializedName("image_front_url")
        private String imageFrontUrl;

        /** URL de la imagen frontal en miniatura (resolución reducida). */
        @SerializedName("image_front_thumb_url")
        private String imageFrontThumbUrl;

        /** Marcas del producto (ej: "Nestlé, Maggi"). */
        @SerializedName("brands")
        private String brands;

        /** Cantidad/contenido neto (ej: "500g", "1L"). */
        @SerializedName("quantity")
        private String quantity;

        /** Categorías en texto libre (ej: "Beverages, Sodas"). */
        @SerializedName("categories")
        private String categories;

        /**
         * Código de barras (EAN, UPC) del producto.
         * Generalmente coincide con el código escaneado.
         */
        @SerializedName("code")
        private String code;

        // ─── Getters ─────────────────────────────────────────────────────────────

        public String getProductName() { return productName; }
        public String getProductNameEn() { return productNameEn; }
        public String getImageFrontUrl() { return imageFrontUrl; }
        public String getImageFrontThumbUrl() { return imageFrontThumbUrl; }
        public String getBrands() { return brands; }
        public String getQuantity() { return quantity; }
        public String getCategories() { return categories; }
        public String getCode() { return code; }

        /**
         * Devuelve el mejor nombre disponible del producto.
         * Prioridad: product_name > product_name_en > vacío.
         *
         * @return Nombre del producto o cadena vacía si no hay ninguno.
         */
        public String getBestName() {
            if (productName != null && !productName.trim().isEmpty()) {
                return productName.trim();
            }
            if (productNameEn != null && !productNameEn.trim().isEmpty()) {
                return productNameEn.trim();
            }
            return "";
        }

        /**
         * Devuelve la mejor URL de imagen disponible.
         * Prioridad: image_front_url > image_front_thumb_url > null.
         *
         * @return URL de imagen o null si no hay ninguna.
         */
        public String getBestImageUrl() {
            if (imageFrontUrl != null && !imageFrontUrl.trim().isEmpty()) {
                return imageFrontUrl.trim();
            }
            if (imageFrontThumbUrl != null && !imageFrontThumbUrl.trim().isEmpty()) {
                return imageFrontThumbUrl.trim();
            }
            return null;
        }
    }
}
