package com.example.myapplication.ui.salida;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.example.myapplication.BuildConfig;
import com.example.myapplication.R;
import com.example.myapplication.config.AppConfigManager;
import com.example.myapplication.data.local.AppDatabase;
import com.example.myapplication.data.local.entity.PaymentEntity;
import com.example.myapplication.data.local.entity.MovementEntity;
import com.example.myapplication.data.local.entity.ProductEntity;
import com.example.myapplication.network.PaymentRepository;
import com.example.myapplication.util.SessionManager;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

import androidx.annotation.NonNull;
import androidx.core.util.Pair;

import static com.example.myapplication.network.PaymentRepository.*;

/**
 * Pantalla "Salida Nueva" del Hub de Inventario.
 * <p>
 * Modo 100% Offline-First para pagos Khipu:
 * - Al crear un pago: se guarda en Room (estado PENDIENTE), datos temporales en SharedPreferences,
 *   y se abre el simulador bancario de Khipu.
 * - Al regresar desde el deep link (ferrestock://pago-exitoso / ferrestock://pago-cancelado):
 *   se verifica el pago y, si está done, se ejecuta el descuento atómico de stock.
 * </p>
 */
public class SalidaNuevaActivity extends AppCompatActivity {

    private SalidaNuevaViewModel viewModel;
    private PaymentRepository paymentRepository;
    private boolean checkingPayment;

    // ─── Lista local de productos para el buscador ───────────────────────────
    private List<ProductEntity> allProducts = new ArrayList<>();
    private ProductEntity selectedProduct = null;

    // ─── Vistas ──────────────────────────────────────────────────────────────
    private MaterialToolbar toolbar;

    // Sección búsqueda
    private AutoCompleteTextView actvProductSearch;

    // Card info producto seleccionado
    private View layoutProductSelected;
    private TextView tvSelectedProductName;
    private TextView tvSelectedProductCategory;
    private TextView tvSelectedProductStock;
    private TextView tvSelectedProductLocation;

    // Sección detalle salida
    private AutoCompleteTextView actvTipoSalida;
    private TextInputLayout tilCantidad;
    private TextInputEditText etCantidad;
    private TextInputLayout tilDestinatario;
    private TextInputEditText etDestinatario;
    private TextInputEditText etNotas;

    // Resumen
    private MaterialCardView cardResumen;
    private TextView tvResumenStockActual;
    private TextView tvResumenCantidad;
    private TextView tvResumenStockFinal;

    // Botón
    private MaterialButton btnRegistrarSalida;
    private MaterialButton btnCobrarKhipu;
    private MaterialButton btnConsultarPago;
    private MaterialButton btnCancelarPagoPendiente;

    // ─── Tipos de salida disponibles ─────────────────────────────────────────
    private static final String TIPO_SALIDA = "Salida de mercadería";
    private static final String TIPO_MERMA = "Merma / Pérdida";

    // Deep link data
    private String returnedPaymentId = null;
    private String returnedTransactionId = null;
    private boolean isPaymentSuccessful = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_salida_nueva);

        initViews();
        initViewModel();
        SessionManager session = SessionManager.getInstance(this);
        paymentRepository = new PaymentRepository(this, session.getUserId(),
                session.getFirebaseUid());
        setupToolbar();
        setupTipoSalidaDropdown();
        setupProductSearch();
        setupListeners();
        observeViewModel();

        // Manejar deep links regresados desde Khipu simulator
        handleIntentDeepLink(getIntent());

        btnConsultarPago.setVisibility(View.VISIBLE);
        updatePendingCancellationVisibility();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntentDeepLink(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Manejar deep links que vengan via onNewIntent
        if (getIntent() != null) {
            handleIntentDeepLink(getIntent());
        }
        verifyLatestPendingPayment(false, false);
    }

    private void handleIntentDeepLink(Intent intent) {
        if (intent == null) return;

        String data = intent.getDataString();
        if (data == null) return;

        Log.i("DeepLink", "Received data: " + data);

        // Parsear deep link: ferrestock://pago-exitoso?payment_id=xxx&transactionId=yyy
        // o ferrestock://pago-cancelado?payment_id=xxx&transactionId=yyy

        String host = data.substring("ferrestock://".length());
        String paymentId = null;
        String transactionId = null;
        boolean isSuccess = false;

        if ("pago-exitoso".equals(host) || data.contains("pago-exitoso")) {
            isSuccess = true;
            int queryIdx = data.indexOf('?');
            if (queryIdx > 0) {
                String query = data.substring(queryIdx + 1);
                String[] params = query.split("&");
                for (String param : params) {
                    String[] pair = param.split("=");
                    if (pair.length == 2) {
                        String key = pair[0];
                        String value = pair[1];
                        if ("payment_id".equals(key)) paymentId = value;
                        if ("transaction_id".equals(key)) transactionId = value;
                    }
                }
            }
            // Si no venían en URL, intentar leer de SharedPreferences temporales
            if (paymentId == null) {
                paymentId = paymentRepository.tempData
                        .getString("temp_payment_id", null);
            }
        } else if ("pago-cancelado".equals(host) || data.contains("pago-cancelado")) {
            isSuccess = false;
            int queryIdx = data.indexOf('?');
            if (queryIdx > 0) {
                String query = data.substring(queryIdx + 1);
                String[] params = query.split("&");
                for (String param : params) {
                    String[] pair = param.split("=");
                    if (pair.length == 2) {
                        String key = pair[0];
                        String value = pair[1];
                        if ("payment_id".equals(key)) paymentId = value;
                        if ("transaction_id".equals(key)) transactionId = value;
                    }
                }
            }
            // Pago cancelado - mostrar alerta y mantener inventario
            handlePaymentCancelled();
            return;
        }

        // Procesar el resultado del pago
        if (paymentId != null) {
            returnedPaymentId = paymentId;
            returnedTransactionId = transactionId;
            isPaymentSuccessful = isSuccess;
            processPaymentReturn(isSuccess, paymentId, transactionId);
        }
    }

    private void processPaymentReturn(boolean isSuccess, String paymentId, String transactionId) {
        if (isSuccess) {
            // Verificar estado y, si está done, ejecutar descuento atómico
            verifyLatestPending(true, new PaymentRepository.StatusCallback() {
                @Override
                public void onVerified(PaymentEntity payment, boolean changed, boolean openPayment) {
                    if (payment != null && changed
                            && ("PAGADO".equals(payment.getStatus())
                            || "PAID".equals(payment.getStatus()))) {
                        // Pago confirmado - el descuento atómico ya se ejecutó en markPaymentCompletedAtomic
                        showPaymentReceipt(payment);
                        updatePendingCancellationVisibility();
                        // Mostrar banner de modo demo
                        showDemoBanner();
                    } else {
                        // Pago aún pendiente o error
                        Snackbar.make(btnCobrarKhipu,
                                "El pago continúa pendiente en Khipu.",
                                Snackbar.LENGTH_LONG).show();
                    }
                }

                @Override
                public void onError(String message) {
                    Snackbar.make(btnCobrarKhipu, message, Snackbar.LENGTH_LONG).show();
                }
            });
        } else {
            // Pago cancelado
            handlePaymentCancelled();
        }
    }

    private void handlePaymentCancelled() {
        // Limpiar datos temporales sin procesar inventario
        paymentRepository.clearTempCartData();

        // Mostrar alerta de pago cancelado
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Pago cancelado")
                .setMessage("El pago fue cancelado. El inventario se mantuvo intacto.")
                .setPositiveButton("Cerrar", (dialog, which) -> {
                    // Regresar a la actividad principal o lista
                    finish();
                })
                .show();
    }

    // ─── Inicialización ──────────────────────────────────────────────────────

    private void initViews() {
        toolbar = findViewById(R.id.toolbar_salida);

        actvProductSearch = findViewById(R.id.actv_product_search);
        layoutProductSelected = findViewById(R.id.layout_product_selected);
        tvSelectedProductName = findViewById(R.id.tv_selected_product_name);
        tvSelectedProductCategory = findViewById(R.id.tv_selected_product_category);
        tvSelectedProductStock = findViewById(R.id.tv_selected_product_stock);
        tvSelectedProductLocation = findViewById(R.id.tv_selected_product_location);

        actvTipoSalida = findViewById(R.id.actv_tipo_salida);
        tilCantidad = findViewById(R.id.til_cantidad);
        etCantidad = findViewById(R.id.et_cantidad);
        tilDestinatario = findViewById(R.id.til_destinatario);
        etDestinatario = findViewById(R.id.et_destinatario);
        etNotas = findViewById(R.id.et_notas);

        cardResumen = findViewById(R.id.card_resumen);
        tvResumenStockActual = findViewById(R.id.tv_resumen_stock_actual);
        tvResumenCantidad = findViewById(R.id.tv_resumen_cantidad);
        tvResumenStockFinal = findViewById(R.id.tv_resumen_stock_final);

        btnRegistrarSalida = findViewById(R.id.btn_registrar_salida);
        btnCobrarKhipu = findViewById(R.id.btn_cobrar_khipu);
        btnConsultarPago = findViewById(R.id.btn_consultar_pago);
        btnCancelarPagoPendiente = findViewById(R.id.btn_cancelar_pago_pendiente);
    }

    private void initViewModel() {
        viewModel = new ViewModelProvider(this).get(SalidaNuevaViewModel.class);
    }

    private void setupToolbar() {
        toolbar.setNavigationOnClickListener(v -> onBackPressed());
    }

    /** Configura el dropdown de tipo de salida (SALIDA o MERMA). */
    private void setupTipoSalidaDropdown() {
        String[] tipos = { TIPO_SALIDA, TIPO_MERMA };
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                this,
                R.layout.spinner_dropdown_item,
                tipos);
        actvTipoSalida.setAdapter(adapter);
        actvTipoSalida.setText(TIPO_SALIDA, false);
        actvTipoSalida.setOnClickListener(v -> actvTipoSalida.showDropDown());
        actvTipoSalida.addTextChangedListener(new SimpleTextWatcher() {
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                boolean esMerma = TIPO_MERMA.equals(s == null ? "" : s.toString());
                btnRegistrarSalida.setText(esMerma ? "REGISTRAR MERMA" : "REGISTRAR SALIDA");
                btnCobrarKhipu.setVisibility(esMerma ? View.GONE : View.VISIBLE);
            }
        });
    }

    /**
     * Configura el AutoCompleteTextView para buscar productos
     * en la lista cargada desde la BD local.
     */
    private void setupProductSearch() {
        actvProductSearch.setOnItemClickListener((parent, view, position, id) -> {
            ProductEntity producto = (ProductEntity) parent.getItemAtPosition(position);
            if (producto != null) {
                onProductSelected(producto);
            }
        });

        // Resetear la selección si el usuario borra el texto
        actvProductSearch.addTextChangedListener(new SimpleTextWatcher() {
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (s == null || s.toString().trim().isEmpty()) {
                    clearProductSelection();
                }
            }
        });
    }

    // ─── Listeners ───────────────────────────────────────────────────────────

    private void setupListeners() {
        // Actualizar resumen cuando cambia la cantidad
        etCantidad.addTextChangedListener(new SimpleTextWatcher() {
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                tilCantidad.setError(null);
                updateResumen();
            }
        });

        // Botón principal
        btnRegistrarSalida.setOnClickListener(v -> validateAndRegister());
        btnCobrarKhipu.setOnClickListener(v -> createKhipuPayment());
        btnConsultarPago.setOnClickListener(v -> consultSavedPayment());
        btnCancelarPagoPendiente.setOnClickListener(v -> confirmCancelQueuedPayment());
    }

    // ─── Observadores ────────────────────────────────────────────────────────

    private void observeViewModel() {
        // Cargar la lista de productos en el AutoCompleteTextView usando el adapter
        // personalizado
        viewModel.getAllProducts().observe(this, products -> {
            if (products == null)
                return;
            allProducts = products;

            if (selectedProduct != null) {
                for (ProductEntity product : products) {
                    if (product.getId() == selectedProduct.getId()) {
                        selectedProduct = product;
                        tvSelectedProductStock.setText("Stock: " + product.getStock() + " uds");
                        updateResumen();
                        break;
                    }
                }
            }

            ProductAutoCompleteAdapter adapter = new ProductAutoCompleteAdapter(
                    SalidaNuevaActivity.this, products);
            actvProductSearch.setAdapter(adapter);
        });
    }

    // ─── Lógica de selección de producto ─────────────────────────────────────

    private void onProductSelected(ProductEntity product) {
        selectedProduct = product;
        layoutProductSelected.setVisibility(View.VISIBLE);
        tvSelectedProductName.setText(product.getName());
        tvSelectedProductCategory.setText(product.getCategory() != null ? product.getCategory() : "Sin categoría");
        tvSelectedProductStock.setText("Stock: " + product.getStock() + " uds");
        tvSelectedProductLocation.setText(product.getLocation() != null ? product.getLocation() : "");
        updateResumen();
    }

    private void clearProductSelection() {
        selectedProduct = null;
        layoutProductSelected.setVisibility(View.GONE);
        cardResumen.setVisibility(View.GONE);
    }

    /** Actualiza el panel de resumen con los valores actuales. */
    private void updateResumen() {
        if (selectedProduct == null) {
            cardResumen.setVisibility(View.GONE);
            return;
        }

        String cantStr = etCantidad.getText() != null ? etCantidad.getText().toString().trim() : "";
        if (cantStr.isEmpty()) {
            cardResumen.setVisibility(View.GONE);
            return;
        }

        int cantidad;
        try {
            cantidad = Integer.parseInt(cantStr);
        } catch (NumberFormatException e) {
            cardResumen.setVisibility(View.GONE);
            return;
        }

        if (cantidad <= 0) {
            cardResumen.setVisibility(View.GONE);
            return;
        }

        if (selectedProduct == null) {
            cardResumen.setVisibility(View.GONE);
            return;
        }

        int stockActual = selectedProduct.getStock();
        int stockFinal = stockActual - cantidad;

        cardResumen.setVisibility(View.VISIBLE);
        tvResumenStockActual.setText(stockActual + " uds");
        tvResumenCantidad.setText("-" + cantidad + " uds");

        if (stockFinal < 0) {
            tvResumenStockFinal.setText("Stock insuficiente");
            tvResumenStockFinal.setTextColor(0xFFFF5252);
        } else {
            tvResumenStockFinal.setText(stockFinal + " uds");
            tvResumenStockFinal.setTextColor(stockFinal < ProductEntity.LOW_STOCK_THRESHOLD
                    ? 0xFFFF9800
                    : 0xFF4CAF50);
        }
    }

    // ─── Validación y registro ────────────────────────────────────────────────

    private void validateAndRegister() {
        Integer validatedQuantity = validateSaleQuantity();
        if (validatedQuantity == null)
            return;

        // Tipo de salida → convertir a constante del modelo
        String tipoTexto = actvTipoSalida.getText().toString();
        String tipoMovimiento = tipoTexto.equals(TIPO_MERMA)
                ? MovementEntity.TYPE_MERMA
                : MovementEntity.TYPE_SALIDA;

        String destinatario = etDestinatario.getText() != null
                ? etDestinatario.getText().toString().trim()
                : "";
        if (destinatario.isEmpty())
            destinatario = "Sin especificar";

        String notas = etNotas.getText() != null
                ? etNotas.getText().toString().trim()
                : "";

        // Registrar en BD local
        btnRegistrarSalida.setEnabled(false);
        btnRegistrarSalida.setText("Registrando…");

        final int cantidadFinal = validatedQuantity;
        viewModel.registrarSalida(
                selectedProduct.getId(),
                cantidadFinal,
                tipoMovimiento,
                destinatario,
                notas).observe(this, resource -> {
                    if (resource == null)
                        return;

                    if (resource.isLoading()) {
                        btnRegistrarSalida.setEnabled(false);
                        btnRegistrarSalida.setText("Registrando…");
                    } else {
                        btnRegistrarSalida.setEnabled(true);
                        btnRegistrarSalida.setText(
                                TIPO_MERMA.equals(actvTipoSalida.getText().toString())
                                        ? "REGISTRAR MERMA"
                                        : "REGISTRAR SALIDA");

                        if (resource.isSuccess()) {
                            Toast.makeText(this,
                                    "Salida registrada: " + cantidadFinal + " uds de " + selectedProduct.getName(),
                                    Toast.LENGTH_LONG).show();
                            finish();
                        } else if (resource.isError()) {
                            Snackbar.make(btnRegistrarSalida,
                                    resource.getMessage() != null
                                            ? resource.getMessage()
                                            : "Error al registrar la salida.",
                                    Snackbar.LENGTH_LONG).show();
                        }
                    }
                });
    }

    private Integer validateSaleQuantity() {
        if (selectedProduct == null) {
            Snackbar.make(btnRegistrarSalida,
                    "Debes seleccionar un producto primero.", Snackbar.LENGTH_LONG).show();
            return null;
        }

        String quantityText = etCantidad.getText() != null
                ? etCantidad.getText().toString().trim()
                : "";
        if (quantityText.isEmpty()) {
            tilCantidad.setError("Ingresa la cantidad a despachar");
            return null;
        }

        final int quantity;
        try {
            quantity = Integer.parseInt(quantityText);
        } catch (NumberFormatException error) {
            tilCantidad.setError("Cantidad inválida");
            return null;
        }

        if (quantity <= 0) {
            tilCantidad.setError("La cantidad debe ser mayor a 0");
            return null;
        }
        if (quantity > selectedProduct.getStock()) {
            tilCantidad.setError("Stock insuficiente (" + selectedProduct.getStock() + " disponibles)");
            return null;
        }

        tilCantidad.setError(null);
        return quantity;
    }

    // ─── Flujo Khipu Offline-First ───────────────────────────────────────────

    private void createKhipuPayment() {
        if (!TIPO_SALIDA.equals(actvTipoSalida.getText().toString())) {
            Snackbar.make(btnCobrarKhipu, "Khipu solo está disponible para salidas de mercadería.",
                    Snackbar.LENGTH_LONG).show();
            return;
        }

        Integer quantity = validateSaleQuantity();
        if (quantity == null)
            return;

        long amount;
        try {
            amount = BigDecimal.valueOf(selectedProduct.getPrice())
                    .multiply(BigDecimal.valueOf(quantity))
                    .setScale(0, RoundingMode.HALF_UP)
                    .longValueExact();
        } catch (NumberFormatException | ArithmeticException error) {
            Snackbar.make(btnCobrarKhipu, "El precio del producto no es válido para cobrar.",
                    Snackbar.LENGTH_LONG).show();
            return;
        }

        if (amount <= 0 || amount > Integer.MAX_VALUE) {
            Snackbar.make(btnCobrarKhipu,
                    "El total debe ser mayor a $0 y no puede superar el límite de pago.",
                    Snackbar.LENGTH_LONG).show();
            return;
        }

        String productName = selectedProduct.getName() == null
                ? "producto"
                : selectedProduct.getName();
        String subjectPrefix = "Venta ferreStock - ";
        int maxProductNameLength = 255 - subjectPrefix.length();
        if (productName.length() > maxProductNameLength) {
            productName = productName.substring(0, maxProductNameLength);
        }
        String subject = subjectPrefix + productName;

        btnCobrarKhipu.setEnabled(false);
        btnCobrarKhipu.setText("CREANDO PAGO...");
        paymentRepository.createPayment((int) amount, subject, selectedProduct.getId(), quantity,
                new PaymentRepository.PaymentCallback() {
                    @Override
                    public void onCreated(PaymentEntity payment) {
                        restoreKhipuButton();
                        btnConsultarPago.setVisibility(View.VISIBLE);
                        btnCancelarPagoPendiente.setVisibility(View.GONE);
                        // El payment_id y los datos del carrito ya fueron guardados
                        // en SharedPreferences temporales por createPayment().
                        // El usuario será redirigido al simulador bancario de Khipu.
                        openKhipuBrowser(payment.getPaymentUrl());
                    }

                    @Override
                    public void onQueued(PaymentEntity payment, String message) {
                        restoreKhipuButton();
                        btnConsultarPago.setVisibility(View.VISIBLE);
                        btnCancelarPagoPendiente.setVisibility(
                                payment.isInventoryProcessed() ? View.GONE : View.VISIBLE);
                        Toast.makeText(SalidaNuevaActivity.this, message, Toast.LENGTH_LONG).show();
                    }

                    @Override
                    public void onError(String message) {
                        restoreKhipuButton();
                        Snackbar.make(btnCobrarKhipu, message, Snackbar.LENGTH_LONG).show();
                    }
                });
    }

    /**
     * Abre el navegador con el simulador bancario de Khipu.
     * El usuario será redirigido de regreso a la app vía deep link:
     * - ferrestock://pago-exitoso (pago aprobado)
     * - ferrestock://pago-cancelado (pago cancelado)
     */
    private void openKhipuBrowser(String paymentUrl) {
        // En una implementación completa, construiríamos la URL completa de Khipu v3
        // y lanzaríamos un Intent.ACTION_VIEW.
        // Por aquí, simulamos la apertura y el usuario regresará via deep link
        // que será capturado en onNewIntent/onResume.
        Log.i("KhipuBrowser", "Opening Khipu simulator for payment URL: " + paymentUrl);

        // Simular la redirección al simulador Khipu - en producción esto sería:
        // startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(paymentUrl)));
        // Pero para el modo demo, mostraremos un mensaje y el deep link
        // será simulado manualmente o via navegador real.

        // Para el modo demostración, abrimos una URL de ejemplo que simula
        // el comportamiento de Khipu y regresa via nuestro deep link personalizado.
        String khipuSimUrl = "https://payment-api.khipu.com/v3/payments?" +
                "amount=" + String.valueOf(amount) +
                "&subject=" + android.net.Uri.encode(subject) +
                "&return_url=ferrestock://pago-exitoso" +
                "&cancel_url=ferrestock://pago-cancelado" +
                "&transaction_id=" + payment.getTransactionId();

        try {
            startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(khipuSimUrl)));
        } catch (android.content.ActivityNotFoundException error) {
            Snackbar.make(btnCobrarKhipu,
                    "No hay un navegador disponible para abrir el pago.", Snackbar.LENGTH_LONG).show();
            restoreKhipuButton();
        }
    }

    private void restoreKhipuButton() {
        btnCobrarKhipu.setEnabled(true);
        btnCobrarKhipu.setText("COBRAR CON KHIPU");
    }

    private void consultSavedPayment() {
        verifyLatestPendingPayment(true, true);
    }

    private void updatePendingCancellationVisibility() {
        paymentRepository.hasCancelableQueuedPayment(cancelable -> btnCancelarPagoPendiente.setVisibility(
                cancelable ? View.VISIBLE : View.GONE));
    }

    // ─── Verificación y confirmación de pago ─────────────────────────────────

    private void verifyLatestPendingPayment(boolean syncQueuedPayment, boolean showFeedback) {
        if (paymentRepository == null || checkingPayment)
            return;
        checkingPayment = true;
        btnConsultarPago.setEnabled(false);
        paymentRepository.verifyLatestPending(syncQueuedPayment,
                new PaymentRepository.StatusCallback() {
                    @Override
                    public void onVerified(PaymentEntity payment, boolean changed, boolean openPayment) {
                        checkingPayment = false;
                        btnConsultarPago.setEnabled(true);
                        if (payment == null) {
                            if (showFeedback) {
                                Snackbar.make(btnConsultarPago, "No hay pagos pendientes para consultar.",
                                        Snackbar.LENGTH_LONG).show();
                            }
                            return;
                        }
                        if (changed && ("PAGADO".equals(payment.getStatus())
                                || "RECHAZADO".equals(payment.getStatus()))) {
                            if ("PAGADO".equals(payment.getStatus())) {
                                String message = payment.isInventoryProcessed()
                                        ? "Pago confirmado y stock descontado."
                                        : "Pago confirmado, pero no se pudo descontar el stock.";
                                Toast.makeText(SalidaNuevaActivity.this, message, Toast.LENGTH_LONG).show();
                            }
                            showPaymentReceipt(payment);
                            updatePendingCancellationVisibility();
                        } else if (showFeedback) {
                            Snackbar.make(btnConsultarPago, "El pago continúa pendiente en Khipu.",
                                    Snackbar.LENGTH_LONG).show();
                        }
                    }

                    @Override
                    public void onError(String message) {
                        checkingPayment = false;
                        btnConsultarPago.setEnabled(true);
                        Snackbar.make(btnConsultarPago, message, Snackbar.LENGTH_LONG).show();
                    }
                });
    }

    private void showPaymentReceipt(PaymentEntity payment) {
        String title = "PAGADO".equals(payment.getStatus())
                ? "Pago confirmado"
                : "Pago rechazado";
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage("Comprobante\n\n"
                        + "Transacción: " + payment.getTransactionId()
                        + "\nProducto / detalle: " + payment.getSubject()
                        + "\nMonto: $" + payment.getAmount()
                        + "\nEstado: " + payment.getStatus()
                        + "\nIVA 19% incluido")
                .setPositiveButton("Cerrar", null)
                .show();
    }

    // ─── Banner de modo demostración ─────────────────────────────────────────

    private void showDemoBanner() {
        // Banner discreto en la pantalla indicando modo demostración
        View demoBanner = getLayoutInflater().inflate(R.layout.layout_demo_banner, null);
        Snackbar.make(findViewById(android.R.id.content),
                "Modo Demostración Técnica — Transferencia simulada con Khipu Desarrollador",
                Snackbar.LENGTH_INDEFINITE)
                .setAction("Entendido", v -> {}).setActionTextColor(getResources().getColor(android.R.color.holo_green_dark))
                .setCustomView(demoBanner)
                .show();
    }

    // ─── Clase auxiliar TextWatcher ───────────────────────────────────────────

    private static abstract class SimpleTextWatcher implements TextWatcher {
        @Override
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {
        }

        @Override
        public void afterTextChanged(Editable s) {
        }
    }
}