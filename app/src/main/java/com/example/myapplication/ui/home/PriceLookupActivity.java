package com.example.myapplication.ui.home;

import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.LiveData;

import com.example.myapplication.R;
import com.example.myapplication.data.local.AppDatabase;
import com.example.myapplication.data.local.entity.ProductEntity;
import com.example.myapplication.util.SessionManager;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.example.myapplication.ui.form.CustomCaptureActivity;
import com.journeyapps.barcodescanner.ScanContract;
import com.journeyapps.barcodescanner.ScanOptions;

import java.text.NumberFormat;
import java.util.Currency;
import java.util.Locale;

public class PriceLookupActivity extends AppCompatActivity {

    private static final String STATE_BARCODE = "scanned_barcode";

    private MaterialCardView resultCard;
    private TextView resultHeading;
    private TextView productName;
    private TextView priceValue;
    private TextView priceUnit;
    private TextView stockValue;
    private TextView barcodeValue;
    private LiveData<ProductEntity> barcodeLookup;
    private AppDatabase database;
    private SessionManager sessionManager;
    private String scannedBarcode;

    private final ActivityResultLauncher<ScanOptions> scannerLauncher =
            registerForActivityResult(new ScanContract(), result -> {
                if (result.getContents() != null && !result.getContents().trim().isEmpty()) {
                    observeScannedProduct(result.getContents().trim());
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_price_lookup);

        database = AppDatabase.getInstance(this);
        sessionManager = SessionManager.getInstance(this);

        MaterialToolbar toolbar = findViewById(R.id.toolbar_price_lookup);
        toolbar.setNavigationOnClickListener(view -> finish());

        resultCard = findViewById(R.id.card_price_result);
        resultHeading = findViewById(R.id.tv_price_result_heading);
        productName = findViewById(R.id.tv_price_product_name);
        priceValue = findViewById(R.id.tv_price_value);
        priceUnit = findViewById(R.id.tv_price_unit);
        stockValue = findViewById(R.id.tv_price_stock);
        barcodeValue = findViewById(R.id.tv_price_barcode);

        MaterialButton scanButton = findViewById(R.id.btn_scan_price);
        scanButton.setOnClickListener(view -> launchScanner());

        if (savedInstanceState != null) {
            scannedBarcode = savedInstanceState.getString(STATE_BARCODE);
            if (scannedBarcode != null && !scannedBarcode.isEmpty()) {
                observeScannedProduct(scannedBarcode);
            }
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        outState.putString(STATE_BARCODE, scannedBarcode);
        super.onSaveInstanceState(outState);
    }

    private void launchScanner() {
        ScanOptions options = new ScanOptions();
        options.setPrompt("Centra el código de barras dentro del recuadro");
        options.setDesiredBarcodeFormats(ScanOptions.ONE_D_CODE_TYPES);
        options.setBeepEnabled(false);
        options.setOrientationLocked(false);
        options.setBarcodeImageEnabled(false);
        options.setCaptureActivity(CustomCaptureActivity.class);
        scannerLauncher.launch(options);
    }

    private void observeScannedProduct(String barcode) {
        scannedBarcode = barcode;
        resultCard.setVisibility(View.VISIBLE);
        resultHeading.setText("Buscando en el inventario...");
        productName.setText("");
        priceValue.setText("");
        priceUnit.setText("");
        stockValue.setText("");
        barcodeValue.setText("Código: " + barcode);

        if (barcodeLookup != null) barcodeLookup.removeObservers(this);
        barcodeLookup = database.productDao()
                .observeProductByBarcodeForUser(barcode, sessionManager.getUserId());
        barcodeLookup.observe(this, this::showProductResult);
    }

    private void showProductResult(ProductEntity product) {
        if (product == null) {
            resultHeading.setText("Producto no encontrado");
            productName.setText("No está registrado en este inventario.");
            priceValue.setText("");
            priceUnit.setText("Agrega el producto y su código para consultar el precio aquí.");
            stockValue.setText("");
            return;
        }

        resultHeading.setText("PRODUCTO EN INVENTARIO");
        productName.setText(product.getName());
        priceValue.setText(formatPrice(product.getPrice()));
        priceUnit.setText(product.isBulk() ? "Precio por bulto" : "Precio por unidad");
        stockValue.setText("Stock disponible: " + product.getStock());
        barcodeValue.setText("Código: " + scannedBarcode);
    }

    private String formatPrice(double price) {
        NumberFormat formatter = NumberFormat.getCurrencyInstance(new Locale("es", "CL"));
        formatter.setCurrency(Currency.getInstance("CLP"));
        formatter.setMaximumFractionDigits(0);
        return formatter.format(price);
    }
}
