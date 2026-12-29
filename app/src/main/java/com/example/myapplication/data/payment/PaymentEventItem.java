package com.example.myapplication.data.payment;

public class PaymentEventItem {

    private final int productId;
    private final String barcode;
    private final int quantity;
    private final long unitPriceMinor;

    public PaymentEventItem(int productId, String barcode, int quantity, long unitPriceMinor) {
        if (productId < 0) {
            throw new IllegalArgumentException("El identificador interno del producto no puede ser negativo.");
        }
        boolean hasProductId = productId > 0;
        boolean hasBarcode = barcode != null && !barcode.trim().isEmpty();
        if (!hasProductId && !hasBarcode) {
            throw new IllegalArgumentException("Cada linea debe identificar un producto por ID o codigo de barras.");
        }
        if (quantity <= 0) {
            throw new IllegalArgumentException("La cantidad debe ser mayor a 0.");
        }
        if (unitPriceMinor < 0) {
            throw new IllegalArgumentException("El precio no puede ser negativo.");
        }

        this.productId = productId;
        this.barcode = barcode == null ? "" : barcode.trim();
        this.quantity = quantity;
        this.unitPriceMinor = unitPriceMinor;
    }

    public int getProductId() {
        return productId;
    }

    public String getBarcode() {
        return barcode;
    }

    public int getQuantity() {
        return quantity;
    }

    public long getUnitPriceMinor() {
        return unitPriceMinor;
    }
}
