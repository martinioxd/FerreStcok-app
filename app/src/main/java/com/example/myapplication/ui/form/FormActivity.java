package com.example.myapplication.ui.form;

import android.os.Bundle;
import android.content.Intent;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.bumptech.glide.Glide;
import com.example.myapplication.R;
import com.example.myapplication.data.local.entity.ProductEntity;
import com.example.myapplication.data.remote.model.OpenFoodFactsResponse;
import com.example.myapplication.ui.dashboard.DashboardActivity;
import com.example.myapplication.util.InventoryNumberUtils;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.switchmaterial.SwitchMaterial;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.journeyapps.barcodescanner.ScanContract;
import com.journeyapps.barcodescanner.ScanOptions;

/**
 * Actividad para Agregar y Editar Productos en el Inventario.
 *
 * Integra:
 * 1. Escáner de código de barras mediante ZXing (ScanContract + ScanOptions).
 * 2. Consulta automática y autorrelleno mediante catálogos de productos vía Retrofit.
 * 3. Selección persistente de imágenes locales mediante Android Activity Result API y Glide.
 * 4. Validación de campos y persistencia asíncrona mediante Room y FormViewModel.
 */
public class FormActivity extends AppCompatActivity {

    private FormViewModel viewModel;

    // ─── Componentes de UI ────────────────────────────────────────────────────────
    private MaterialToolbar toolbar;
    private ImageView imgProductPreview;
    private TextView tvImagePlaceholder;
    private MaterialButton btnSelectImage;
    private MaterialButton btnScanBarcode;
    private View layoutBarcodeResult;
    private TextView tvBarcodeValue;
    private View layoutApiLoading;

    private TextInputLayout tilName;
    private TextInputEditText etName;
    private TextInputLayout tilCategory;
    private AutoCompleteTextView spinnerCategory;
    private TextInputLayout tilLocation;
    private TextInputEditText etLocation;
    private TextInputLayout tilPrice;
    private TextInputEditText etPrice;
    private TextInputLayout tilStock;
    private TextInputEditText etStock;

    private SwitchMaterial switchIsBulk;
    private TextView tvUnitTypeDescription;
    private MaterialButton btnSaveProduct;

    // ─── Launchers de Activity Result ────────────────────────────────────────────

    /**
     * Launcher para el escáner ZXing.
     * Al completarse, envía el código leído al FormViewModel.
     */
    private final ActivityResultLauncher<ScanOptions> barcodeScannerLauncher =
            registerForActivityResult(new ScanContract(), result -> {
                if (result.getContents() != null && !result.getContents().trim().isEmpty()) {
                    String barcode = result.getContents().trim();
                    Toast.makeText(this, "Código detectado: " + barcode, Toast.LENGTH_SHORT).show();
                    viewModel.onBarcodeScanned(
                            barcode,
                            spinnerCategory.getText() == null
                                    ? ""
                                    : spinnerCategory.getText().toString()
                    );
                }
            });

    /**
     * Launcher para elegir y conservar acceso a una imagen local.
     */
    private final ActivityResultLauncher<String[]> galleryImageLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null) {
                    try {
                        getContentResolver().takePersistableUriPermission(
                                uri,
                                Intent.FLAG_GRANT_READ_URI_PERMISSION
                        );
                        viewModel.setImageFromGallery(uri);
                    } catch (SecurityException error) {
                        Toast.makeText(this, R.string.image_access_error, Toast.LENGTH_LONG).show();
                    }
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_form);

        initViews();
        initViewModel();
        setupToolbar();
        setupSpinner();
        setupListeners();
        observeViewModel();
        checkEditModeIntent();
    }

    private void initViews() {
        toolbar = findViewById(R.id.toolbar_form);
        imgProductPreview = findViewById(R.id.img_product_preview);
        tvImagePlaceholder = findViewById(R.id.tv_image_placeholder);
        btnSelectImage = findViewById(R.id.btn_select_image);
        btnScanBarcode = findViewById(R.id.btn_scan_barcode);
        layoutBarcodeResult = findViewById(R.id.layout_barcode_result);
        tvBarcodeValue = findViewById(R.id.tv_barcode_value);
        layoutApiLoading = findViewById(R.id.layout_api_loading);

        tilName = findViewById(R.id.til_name);
        etName = findViewById(R.id.et_name);
        tilCategory = findViewById(R.id.til_category);
        spinnerCategory = findViewById(R.id.spinner_category);
        tilLocation = findViewById(R.id.til_location);
        etLocation = findViewById(R.id.et_location);
        tilPrice = findViewById(R.id.til_price);
        etPrice = findViewById(R.id.et_price);
        tilStock = findViewById(R.id.til_stock);
        etStock = findViewById(R.id.et_stock);

        switchIsBulk = findViewById(R.id.switch_is_bulk);
        tvUnitTypeDescription = findViewById(R.id.tv_unit_type_description);
        btnSaveProduct = findViewById(R.id.btn_save_product);
    }

    /**
     * Configura el dropdown de categoría usando AutoCompleteTextView (patrón
     * ExposedDropdownMenu de Material Design). El campo es de solo lectura;
     * al tocarlo despliega la lista de opciones.
     */
    private void setupSpinner() {
        String[] categories = getResources().getStringArray(R.array.categories);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                this,
                R.layout.spinner_dropdown_item,
                categories
        );
        spinnerCategory.setAdapter(adapter);
        // Mostrar la primera opción como hint
        spinnerCategory.setText(categories[0], false);
        // Al tocar el campo, desplegar todas las opciones
        spinnerCategory.setOnClickListener(v -> spinnerCategory.showDropDown());
    }

    private void initViewModel() {
        viewModel = new ViewModelProvider(this).get(FormViewModel.class);
    }

    private void setupToolbar() {
        toolbar.setNavigationOnClickListener(v -> onBackPressed());
    }

    private void setupListeners() {
        // Botón Escanear Código de Barras (ZXing)
        btnScanBarcode.setOnClickListener(v -> launchBarcodeScanner());

        // Botón para agregar o cambiar la imagen del producto
        btnSelectImage.setOnClickListener(v -> galleryImageLauncher.launch(new String[]{"image/*"}));

        // Switch Tipo de Unidad
        switchIsBulk.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked) {
                tvUnitTypeDescription.setText(R.string.switch_bulk);
                tilStock.setSuffixText("bultos");
            } else {
                tvUnitTypeDescription.setText(R.string.switch_unit);
                tilStock.setSuffixText("uds");
            }
        });

        // Botón Guardar Producto
        btnSaveProduct.setOnClickListener(v -> validateAndSave());

        // Limpiar errores en tiempo real al escribir
        setupErrorClearingOnTextChange();
    }

    /**
     * Configura y lanza el escáner ZXing.
     */
    private void launchBarcodeScanner() {
        ScanOptions options = new ScanOptions();
        options.setPrompt("Apunta la cámara al código de barras del producto");
        options.setBeepEnabled(true);
        options.setOrientationLocked(false);
        options.setBarcodeImageEnabled(false);
        options.setCaptureActivity(CustomCaptureActivity.class);
        barcodeScannerLauncher.launch(options);
    }

    private void observeViewModel() {
        // Observar imagen seleccionada (remota o local)
        viewModel.getSelectedImageUrl().observe(this, imageUrl -> {
            if (imageUrl != null && !imageUrl.trim().isEmpty()) {
                tvImagePlaceholder.setVisibility(View.GONE);
                Glide.with(this)
                        .load(imageUrl)
                        .placeholder(android.R.drawable.ic_menu_gallery)
                        .error(android.R.drawable.ic_menu_gallery)
                        .fitCenter()
                        .into(imgProductPreview);
            } else {
                tvImagePlaceholder.setVisibility(View.VISIBLE);
                imgProductPreview.setImageResource(android.R.drawable.ic_menu_gallery);
            }
        });

        // Observar código de barras escaneado
        viewModel.getScannedBarcode().observe(this, barcode -> {
            if (barcode != null && !barcode.trim().isEmpty()) {
                layoutBarcodeResult.setVisibility(View.VISIBLE);
                tvBarcodeValue.setText(barcode);
            } else {
                layoutBarcodeResult.setVisibility(View.GONE);
            }
        });

        // Observar estado de consulta a los catálogos de productos
        viewModel.getApiFetchResult().observe(this, resource -> {
            if (resource == null) return;

            if (resource.isLoading()) {
                layoutApiLoading.setVisibility(View.VISIBLE);
                btnScanBarcode.setEnabled(false);
            } else {
                layoutApiLoading.setVisibility(View.GONE);
                btnScanBarcode.setEnabled(true);

                if (resource.isSuccess() && resource.getData() != null) {
                    OpenFoodFactsResponse response = resource.getData();
                    if (response.isFound() && response.getProduct() != null) {
                        OpenFoodFactsResponse.Product product = response.getProduct();

                        // Autorrellenar nombre si no ha sido editado
                        String bestName = product.getBestName();
                        if (!bestName.isEmpty() && (etName.getText() == null || etName.getText().toString().trim().isEmpty())) {
                            etName.setText(bestName);
                        }

                        // Autorrellenar imagen si viene en la API
                        String bestImage = product.getBestImageUrl();
                        if (bestImage != null && !bestImage.isEmpty()) {
                            viewModel.setImageUrl(bestImage);
                        }

                        Toast.makeText(this, "Producto encontrado: " + (bestName.isEmpty() ? "OK" : bestName), Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(this, "Producto no encontrado en los catálogos. Ingresa los datos y agrega una imagen.", Toast.LENGTH_LONG).show();
                    }
                } else if (resource.isError()) {
                    String message = resource.getMessage() != null
                            ? resource.getMessage()
                            : "No se pudo consultar los catálogos de productos.";
                    Toast.makeText(this, message, Toast.LENGTH_LONG).show();
                }
            }
        });

        // Observar resultado de la operación Guardar
        viewModel.getSaveResult().observe(this, resource -> {
            if (resource == null) return;

            if (resource.isLoading()) {
                btnSaveProduct.setEnabled(false);
                btnSaveProduct.setText("Guardando…");
            } else {
                btnSaveProduct.setEnabled(true);
                btnSaveProduct.setText(R.string.btn_save);

                if (resource.isSuccess()) {
                    Toast.makeText(this, "Producto guardado correctamente", Toast.LENGTH_SHORT).show();
                    finish();
                } else if (resource.isError()) {
                    Snackbar.make(btnSaveProduct, resource.getMessage() != null ? resource.getMessage() : "Error al guardar el producto", Snackbar.LENGTH_LONG).show();
                }
            }
        });
    }

    /**
     * Verifica si se inició la actividad para editar un producto existente.
     */
    private void checkEditModeIntent() {
        if (getIntent().hasExtra(DashboardActivity.EXTRA_PRODUCT_ID)) {
            int productId = getIntent().getIntExtra(DashboardActivity.EXTRA_PRODUCT_ID, -1);
            if (productId != -1) {
                toolbar.setTitle(R.string.form_title_edit);

                viewModel.getProductById(productId).observe(this, product -> {
                    if (product != null && !viewModel.isEditMode()) {
                        viewModel.initEditMode(product);
                        populateFieldsForEdit(product);
                    }
                });
            }
        }
    }

    /**
     * Rellena los campos con los datos del producto en modo edición.
     */
    private void populateFieldsForEdit(ProductEntity product) {
        etName.setText(product.getName());
        etLocation.setText(product.getLocation());
        etPrice.setText(String.valueOf(product.getPrice()));
        etStock.setText(String.valueOf(product.getStock()));
        switchIsBulk.setChecked(product.isBulk());

        // Seleccionar categoría en el AutoCompleteTextView
        if (product.getCategory() != null) {
            spinnerCategory.setText(product.getCategory(), false);
        }
    }

    /**
     * Valida los campos obligatorios y envía los datos al FormViewModel.
     */
    private void validateAndSave() {
        boolean isValid = true;

        String name = etName.getText() != null ? etName.getText().toString().trim() : "";
        if (name.isEmpty()) {
            tilName.setError("El nombre del producto es obligatorio");
            isValid = false;
        } else {
            tilName.setError(null);
        }

        String location = etLocation.getText() != null ? etLocation.getText().toString().trim() : "";
        if (location.isEmpty()) {
            tilLocation.setError("La ubicación en bodega es obligatoria");
            isValid = false;
        } else {
            tilLocation.setError(null);
        }

        String priceStr = etPrice.getText() != null ? etPrice.getText().toString().trim() : "";
        double price = 0;
        if (priceStr.isEmpty()) {
            tilPrice.setError("Ingresa el precio del producto");
            isValid = false;
        } else {
            try {
                price = Double.parseDouble(priceStr);
                if (price < 0) {
                    tilPrice.setError("El precio debe ser mayor o igual a 0");
                    isValid = false;
                } else {
                    tilPrice.setError(null);
                }
            } catch (NumberFormatException e) {
                tilPrice.setError("Precio inválido");
                isValid = false;
            }
        }

        String stockStr = etStock.getText() != null ? etStock.getText().toString().trim() : "";
        int stock = 0;
        if (stockStr.isEmpty()) {
            tilStock.setError("Ingresa la cantidad en stock");
            isValid = false;
        } else {
            Integer parsedStock = InventoryNumberUtils.parseNonNegativeStock(stockStr);
            if (parsedStock == null) {
                if (InventoryNumberUtils.parseInteger(stockStr) == null) {
                    tilStock.setError("Cantidad de stock inválida");
                } else {
                    tilStock.setError("El stock no puede ser negativo");
                }
                isValid = false;
            } else {
                stock = parsedStock;
                tilStock.setError(null);
            }
        }

        if (!isValid) return;

        // Categoría seleccionada
        String category = spinnerCategory.getText() != null ? spinnerCategory.getText().toString().trim() : "";
        if (category.equals("Selecciona una categoría") || category.isEmpty()) {
            category = "Otro";
        }

        boolean isBulk = switchIsBulk.isChecked();

        // Enviar al ViewModel para persistencia en Room en hilo secundario
        viewModel.saveProduct(name, category, location, price, stock, isBulk);
    }

    private void setupErrorClearingOnTextChange() {
        etName.addTextChangedListener(new SimpleTextWatcher() {
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                tilName.setError(null);
            }
        });
        etLocation.addTextChangedListener(new SimpleTextWatcher() {
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                tilLocation.setError(null);
            }
        });
        etPrice.addTextChangedListener(new SimpleTextWatcher() {
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                tilPrice.setError(null);
            }
        });
        etStock.addTextChangedListener(new SimpleTextWatcher() {
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                tilStock.setError(null);
            }
        });
    }

    private static abstract class SimpleTextWatcher implements TextWatcher {
        @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
        @Override public void afterTextChanged(Editable s) {}
    }
}
