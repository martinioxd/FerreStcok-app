package com.example.myapplication.ui.home;

import android.content.Intent;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.LiveData;

import com.example.myapplication.R;
import com.example.myapplication.config.AppConfigManager;
import com.example.myapplication.config.AppPreferencesManager;
import com.example.myapplication.config.AppThemeManager;
import com.example.myapplication.data.local.AppDatabase;
import com.example.myapplication.data.local.entity.MovementEntity;
import com.example.myapplication.data.repository.InventoryRepository;
import com.example.myapplication.ui.auth.LoginActivity;
import com.example.myapplication.ui.dashboard.DashboardActivity;
import com.example.myapplication.ui.form.FormActivity;
import com.example.myapplication.ui.history.HistoryActivity;
import com.example.myapplication.ui.salida.SalidaNuevaActivity;
import com.example.myapplication.util.SessionManager;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.gms.auth.api.signin.GoogleSignInOptions;
import com.google.firebase.auth.FirebaseAuth;

import java.util.HashSet;
import java.util.Set;

/**
 * Pantalla principal (Hub Neumórfico) de la aplicación.
 * Presenta accesos de inventario y preferencias de la aplicación.
 *
 * Navegación configurada:
 *  - PRODUCTOS      → DashboardActivity  (inventario completo)
 *  - DOCUMENTOS     → HistoryActivity    (historial: todas las salidas registradas)
 *  - INFORMES       → Reporte financiero de pagos Khipu
 *  - GASTOS         → HistoryActivity    (filtrado por MERMA)
 *  - ENTRADA NUEVA  → FormActivity       (agregar producto al inventario)
 *  - SALIDA NUEVA   → SalidaNuevaActivity(registrar despacho de stock)
 *  - CONSULTA PRECIOS → Consulta local por código de barras
 *  - CONFIGURACIÓN  → Preferencias de apariencia y accesos
 *  - AYUDA          → Diálogo de ayuda y soporte
 */
public class HomeActivity extends AppCompatActivity {

    /** Extra para pre-filtrar el historial por tipo de movimiento. */
    public static final String EXTRA_HISTORY_FILTER = "history_filter";
    public static final String EXTRA_SEARCH_QUERY = "search_query";
    public static final String EXTRA_OPEN_SEARCH_FOCUS = "open_search_focus";

    private FrameLayout cardProductos;
    private FrameLayout cardDocumentos;
    private FrameLayout cardInformes;
    private FrameLayout cardGastos;
    private FrameLayout cardEntradaNueva;
    private FrameLayout cardSalidaNueva;
    private FrameLayout cardConfiguracion;
    private FrameLayout cardAyuda;
    private FrameLayout cardConsultaPrecios;
    private GridLayout homeGrid;
    private TextView tvProductosCount;
    private TextView tvDocumentosCount;
    private TextView tvInformesCount;
    private TextView tvGastosCount;
    private TextView tvBranchName;
    private ImageView btnMenu;
    private ImageView btnSearch;

    private SessionManager sessionManager;
    private AppDatabase database;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        sessionManager = SessionManager.getInstance(this);

        // Verificar sesión activa
        if (!sessionManager.isLoggedIn()) {
            Intent i = new Intent(this, LoginActivity.class);
            i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(i);
            finish();
            return;
        }

        setContentView(R.layout.activity_main);

        // Inicializar el repositorio con el UID de Firebase de la sesión activa.
        InventoryRepository.getInstance(
            this,
            sessionManager.getUserId(),
            sessionManager.getFirebaseUid()
        );

        initViews();
        observeCounts();
        setupListeners();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (sessionManager == null || !sessionManager.isLoggedIn()) return;

        InventoryRepository.getInstance(
                this,
                sessionManager.getUserId(),
                sessionManager.getFirebaseUid()
        ).refreshFromFirebase();
    }

    private void initViews() {
        cardProductos    = findViewById(R.id.card_productos);
        cardDocumentos   = findViewById(R.id.card_documentos);
        cardInformes     = findViewById(R.id.card_informes);
        cardGastos       = findViewById(R.id.card_gastos);
        cardEntradaNueva = findViewById(R.id.card_entrada_nueva);
        cardSalidaNueva  = findViewById(R.id.card_salida_nueva);
        cardConfiguracion = findViewById(R.id.card_configuracion);
        cardAyuda        = findViewById(R.id.card_ayuda);
        cardConsultaPrecios = findViewById(R.id.card_consulta_precios);
        homeGrid = findViewById(R.id.home_grid);
        tvProductosCount = findViewById(R.id.tv_productos_count);
        tvDocumentosCount = findViewById(R.id.tv_documentos_count);
        tvInformesCount = findViewById(R.id.tv_informes_count);
        tvGastosCount = findViewById(R.id.tv_gastos_count);
        tvBranchName = findViewById(R.id.tv_branch_name);
        btnMenu = findViewById(R.id.btn_menu);
        btnSearch = findViewById(R.id.btn_search);
        applyHomePreferences();
    }

    private void observeCounts() {
        database = AppDatabase.getInstance(this);
        int userId = sessionManager.getUserId();

        database.productDao().observeProductCount(userId).observe(this,
                count -> tvProductosCount.setText(formatCount(count, "producto", "productos")));

        LiveData<Integer> documentCount = database.movementDao()
                .observeMovementCountByType(MovementEntity.TYPE_SALIDA, userId);
        documentCount.observe(this,
                count -> tvDocumentosCount.setText(formatCount(count, "registro", "registros")));

        tvInformesCount.setText("Pagos confirmados del mes");

        database.movementDao()
                .observeMovementCountByType(MovementEntity.TYPE_MERMA, userId)
                .observe(this,
                        count -> tvGastosCount.setText(formatCount(count, "registro", "registros")));
    }

    private String formatCount(Integer count, String singular, String plural) {
        int value = count == null ? 0 : count;
        return value + " " + (value == 1 ? singular : plural);
    }

    private void setupListeners() {
        if (btnMenu != null) {
            btnMenu.setOnClickListener(v -> showNavigationPanel());
        }

        if (btnSearch != null) {
            btnSearch.setOnClickListener(v -> showQuickSearchDialog());
        }

        // ─── PRODUCTOS ─────────────────────────────────────────────────────
        cardProductos.setOnClickListener(v -> startActivity(new Intent(this, DashboardActivity.class)));

        // ─── DOCUMENTOS ────────────────────────────────────────────────────
        cardDocumentos.setOnClickListener(v -> {
            Intent intent = new Intent(this, HistoryActivity.class);
            intent.putExtra(EXTRA_HISTORY_FILTER, MovementEntity.TYPE_SALIDA);
            startActivity(intent);
        });

        // ─── INFORMES ──────────────────────────────────────────────────────
        cardInformes.setOnClickListener(v -> startActivity(new Intent(this, HistoryActivity.class)));

        // ─── GASTOS ────────────────────────────────────────────────────────
        cardGastos.setOnClickListener(v -> {
            Intent intent = new Intent(this, HistoryActivity.class);
            intent.putExtra(EXTRA_HISTORY_FILTER, MovementEntity.TYPE_MERMA);
            startActivity(intent);
        });

        // ─── ENTRADA NUEVA ─────────────────────────────────────────────────
        cardEntradaNueva.setOnClickListener(v -> startActivity(new Intent(this, FormActivity.class)));

        // ─── SALIDA NUEVA ──────────────────────────────────────────────────
        cardSalidaNueva.setOnClickListener(v -> startActivity(new Intent(this, SalidaNuevaActivity.class)));

        // ─── CONFIGURACIÓN ─────────────────────────────────────────────────
        cardConfiguracion.setOnClickListener(v -> showConfiguracionDialog());

        // ─── AYUDA ─────────────────────────────────────────────────────────
        cardAyuda.setOnClickListener(v -> showAyudaDialog());

        cardConsultaPrecios.setOnClickListener(v ->
                startActivity(new Intent(this, PriceLookupActivity.class)));
    }

    private void applyHomePreferences() {
        Set<String> visible = AppPreferencesManager.getVisibleShortcuts(this);
        String[] keys = {
                AppPreferencesManager.SHORTCUT_PRODUCTS,
                AppPreferencesManager.SHORTCUT_DOCUMENTS,
                AppPreferencesManager.SHORTCUT_REPORTS,
                AppPreferencesManager.SHORTCUT_WASTE,
                AppPreferencesManager.SHORTCUT_INCOMING,
                AppPreferencesManager.SHORTCUT_OUTGOING,
                AppPreferencesManager.SHORTCUT_SETTINGS,
                AppPreferencesManager.SHORTCUT_HELP
        };
        FrameLayout[] cards = {
                cardProductos, cardDocumentos, cardInformes, cardGastos,
                cardEntradaNueva, cardSalidaNueva, cardConfiguracion, cardAyuda
        };

        // Asegurar que rowCount soporte temporalmente las filas antes de reasignar LayoutParams
        homeGrid.setRowCount(Math.max(homeGrid.getRowCount(), (cards.length + 1) / 2 + 1));

        int visibleGridCards = 0;
        for (int i = 0; i < cards.length; i++) {
            boolean isVisible = visible.contains(keys[i]);
            cards[i].setVisibility(isVisible ? View.VISIBLE : View.GONE);
            GridLayout.LayoutParams params =
                    (GridLayout.LayoutParams) cards[i].getLayoutParams();
            if (isVisible) {
                params.rowSpec = GridLayout.spec(visibleGridCards / 2, 1f);
                params.columnSpec = GridLayout.spec(visibleGridCards % 2, 1, 1f);
                visibleGridCards++;
            } else {
                params.rowSpec = GridLayout.spec(0, 1f);
                params.columnSpec = GridLayout.spec(0, 1, 1f);
            }
            cards[i].setLayoutParams(params);
        }

        boolean showPriceLookup = visible.contains(AppPreferencesManager.SHORTCUT_PRICE_LOOKUP);
        cardConsultaPrecios.setVisibility(showPriceLookup ? View.VISIBLE : View.GONE);
        GridLayout.LayoutParams priceParams =
                (GridLayout.LayoutParams) cardConsultaPrecios.getLayoutParams();
        int priceRow = (visibleGridCards + 1) / 2;
        priceParams.rowSpec = GridLayout.spec(showPriceLookup ? priceRow : 0, 1f);
        priceParams.columnSpec = showPriceLookup
                ? GridLayout.spec(0, 2, 2f)
                : GridLayout.spec(0, 1, 1f);
        cardConsultaPrecios.setLayoutParams(priceParams);

        int rowCount = (visibleGridCards + 1) / 2 + (showPriceLookup ? 1 : 0);
        homeGrid.setRowCount(Math.max(1, rowCount));
        tvBranchName.setText(AppPreferencesManager.getBranchName(this));
    }

    private void showNavigationPanel() {
        BottomSheetDialog bottomSheetDialog = new BottomSheetDialog(this);
        View sheetView = LayoutInflater.from(this).inflate(R.layout.bottom_sheet_navigation_panel, null);
        bottomSheetDialog.setContentView(sheetView);

        TextView tvUser = sheetView.findViewById(R.id.sheet_user_name);
        String name = sessionManager.getDisplayName();
        if (name == null || name.trim().isEmpty()) {
            name = sessionManager.getUsername();
        }
        if (name != null && !name.trim().isEmpty() && tvUser != null) {
            tvUser.setText(name);
        }

        View optInventory = sheetView.findViewById(R.id.sheet_option_inventory);
        View optHistory = sheetView.findViewById(R.id.sheet_option_history);
        View optConfig = sheetView.findViewById(R.id.sheet_option_config);
        View optChangeAccount = sheetView.findViewById(R.id.sheet_option_change_account);
        View optLogout = sheetView.findViewById(R.id.sheet_option_logout);

        if (optInventory != null) {
            optInventory.setOnClickListener(v -> {
                bottomSheetDialog.dismiss();
                startActivity(new Intent(this, DashboardActivity.class));
            });
        }

        if (optHistory != null) {
            optHistory.setOnClickListener(v -> {
                bottomSheetDialog.dismiss();
                startActivity(new Intent(this, HistoryActivity.class));
            });
        }

        if (optConfig != null) {
            optConfig.setOnClickListener(v -> {
                bottomSheetDialog.dismiss();
                showConfiguracionDialog();
            });
        }

        if (optChangeAccount != null) {
            optChangeAccount.setOnClickListener(v -> {
                bottomSheetDialog.dismiss();
                switchAccount();
            });
        }

        if (optLogout != null) {
            optLogout.setOnClickListener(v -> {
                bottomSheetDialog.dismiss();
                performLogout();
            });
        }

        bottomSheetDialog.show();
    }

    private void switchAccount() {
        FirebaseAuth.getInstance().signOut();
        GoogleSignIn.getClient(this, new GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                .requestEmail()
                .build()).signOut();
        sessionManager.clearSession();

        Intent i = new Intent(this, LoginActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        i.putExtra("force_google_account_picker", true);
        startActivity(i);
        finish();
    }

    private void showQuickSearchDialog() {
        BottomSheetDialog searchDialog = new BottomSheetDialog(this);
        View searchView = LayoutInflater.from(this).inflate(R.layout.dialog_quick_search, null);
        searchDialog.setContentView(searchView);

        TextInputEditText etSearch = searchView.findViewById(R.id.et_quick_search);
        View btnAll = searchView.findViewById(R.id.btn_all_products);
        View btnDoSearch = searchView.findViewById(R.id.btn_do_search);

        Runnable performSearch = () -> {
            String query = etSearch != null && etSearch.getText() != null
                    ? etSearch.getText().toString().trim()
                    : "";
            searchDialog.dismiss();

            Intent intent = new Intent(this, DashboardActivity.class);
            if (!query.isEmpty()) {
                intent.putExtra(EXTRA_SEARCH_QUERY, query);
            } else {
                intent.putExtra(EXTRA_OPEN_SEARCH_FOCUS, true);
            }
            startActivity(intent);
        };

        if (btnDoSearch != null) {
            btnDoSearch.setOnClickListener(v -> performSearch.run());
        }

        if (btnAll != null) {
            btnAll.setOnClickListener(v -> {
                searchDialog.dismiss();
                startActivity(new Intent(this, DashboardActivity.class));
            });
        }

        if (etSearch != null) {
            etSearch.setOnEditorActionListener((v, actionId, event) -> {
                performSearch.run();
                return true;
            });
        }

        searchDialog.show();
    }

    private void performLogout() {
        FirebaseAuth.getInstance().signOut();
        GoogleSignIn.getClient(this, new GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                .requestEmail()
                .build()).signOut();
        sessionManager.clearSession();
        Intent i = new Intent(this, LoginActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(i);
        finish();
    }

    private void showQuickActionsDialog() {
        String[] options = {
                "Ver inventario",
                "Entrada nueva",
                "Salida nueva",
                "Configuración",
                "Cerrar sesión"
        };

        new AlertDialog.Builder(this)
                .setTitle("Acciones rápidas")
                .setItems(options, (dialog, which) -> {
                    switch (which) {
                        case 0:
                            startActivity(new Intent(this, DashboardActivity.class));
                            break;
                        case 1:
                            startActivity(new Intent(this, FormActivity.class));
                            break;
                        case 2:
                            startActivity(new Intent(this, SalidaNuevaActivity.class));
                            break;
                        case 3:
                            showConfiguracionDialog();
                            break;
                        case 4:
                            performLogout();
                            break;
                    }
                })
                .show();
    }

    /** Muestra las preferencias locales de la aplicación. */
    private void showConfiguracionDialog() {
        BottomSheetDialog settingsDialog = new BottomSheetDialog(this);
        View settingsView = LayoutInflater.from(this)
                .inflate(R.layout.sheet_app_settings, null);
        settingsDialog.setContentView(settingsView);

        TextView themeSummary = settingsView.findViewById(R.id.setting_theme_summary);
        TextView branchSummary = settingsView.findViewById(R.id.setting_branch_summary);
        TextView backendSummary = settingsView.findViewById(R.id.setting_backend_summary);
        TextView shortcutsSummary = settingsView.findViewById(R.id.setting_shortcuts_summary);
        updateSettingsSummaries(themeSummary, branchSummary, backendSummary, shortcutsSummary);

        final long[] lastClickMs = {0L};
        View.OnClickListener guardedClick = view -> {
            long now = android.os.SystemClock.elapsedRealtime();
            if (now - lastClickMs[0] < 400L) {
                return;
            }
            lastClickMs[0] = now;
            int id = view.getId();
            if (id == R.id.setting_theme_row) {
                showThemePreferenceDialog();
            } else if (id == R.id.setting_branch_row) {
                showBranchNameEditor(branchSummary);
            } else if (id == R.id.setting_backend_row) {
                showBackendUrlEditor(backendSummary);
            } else if (id == R.id.setting_shortcuts_row) {
                showHomeShortcutsEditor(shortcutsSummary);
            } else if (id == R.id.setting_reset) {
                confirmResetPreferences();
            }
        };

        int[] rowIds = {
                R.id.setting_theme_row,
                R.id.setting_branch_row,
                R.id.setting_backend_row,
                R.id.setting_shortcuts_row,
                R.id.setting_reset
        };
        for (int rowId : rowIds) {
            View row = settingsView.findViewById(rowId);
            if (row != null) {
                row.setOnClickListener(null);
                row.setOnClickListener(guardedClick);
            }
        }

        settingsDialog.show();
    }

    private void updateSettingsSummaries(
            TextView themeSummary,
            TextView branchSummary,
            TextView backendSummary,
            TextView shortcutsSummary
    ) {
        String[] themeNames = {"Según el dispositivo", "Claro", "Oscuro"};
        int theme = AppThemeManager.getTheme(this);
        themeSummary.setText(theme >= 0 && theme < themeNames.length
                ? themeNames[theme]
                : themeNames[AppThemeManager.THEME_SYSTEM]);
        branchSummary.setText(AppPreferencesManager.getBranchName(this));
        String backendUrl = new AppConfigManager(this).getBackendBaseUrl();
        backendSummary.setText(backendUrl.isEmpty() ? "No configurado" : backendUrl);
        int shortcutCount = AppPreferencesManager.getVisibleShortcuts(this).size();
        shortcutsSummary.setText(shortcutCount + (shortcutCount == 1
                ? " acceso visible"
                : " accesos visibles"));
    }

    private void showBackendUrlEditor(TextView backendSummary) {
        TextInputLayout inputLayout = new TextInputLayout(this);
        inputLayout.setBoxBackgroundMode(TextInputLayout.BOX_BACKGROUND_OUTLINE);
        inputLayout.setHint("https://tu-backend-publico");
        int horizontalPadding = (int) (24 * getResources().getDisplayMetrics().density);
        inputLayout.setPadding(horizontalPadding, 0, horizontalPadding, 0);

        TextInputEditText input = new TextInputEditText(inputLayout.getContext());
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(512)});
        input.setText(new AppConfigManager(this).getBackendBaseUrl());
        inputLayout.addView(input, new TextInputLayout.LayoutParams(
                TextInputLayout.LayoutParams.MATCH_PARENT,
                TextInputLayout.LayoutParams.WRAP_CONTENT
        ));

        AlertDialog editor = new AlertDialog.Builder(this)
                .setTitle("Backend de pagos Khipu")
                .setMessage("Ingresa la URL HTTPS pública. La clave Khipu se configura solo en el servidor.")
                .setView(inputLayout)
                .setPositiveButton("Guardar", null)
                .setNegativeButton("Cancelar", null)
                .create();
        editor.setOnShowListener(ignored ->
                editor.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
                    String backendUrl = input.getText() == null
                            ? ""
                            : input.getText().toString().trim();
                    AppConfigManager config = new AppConfigManager(this);
                    if (!config.setBackendBaseUrl(backendUrl)) {
                        inputLayout.setError("Usa una URL HTTPS pública válida.");
                        return;
                    }
                    String savedUrl = config.getBackendBaseUrl();
                    backendSummary.setText(savedUrl.isEmpty() ? "No configurado" : savedUrl);
                    editor.dismiss();
                }));
        editor.show();
    }

    private void showThemePreferenceDialog() {
        String[] themes = {"Seguir el tema del dispositivo", "Claro", "Oscuro"};
        new AlertDialog.Builder(this)
                .setTitle("Apariencia")
                .setSingleChoiceItems(themes, AppThemeManager.getTheme(this), (dialog, which) -> {
                    AppThemeManager.setTheme(this, which);
                    dialog.dismiss();
                })
                .setNegativeButton("Cerrar", null)
                .show();
    }

    private void showBranchNameEditor(TextView branchSummary) {
        TextInputLayout inputLayout = new TextInputLayout(this);
        inputLayout.setBoxBackgroundMode(TextInputLayout.BOX_BACKGROUND_OUTLINE);
        inputLayout.setHint("Nombre del local o sucursal");
        int horizontalPadding = (int) (24 * getResources().getDisplayMetrics().density);
        inputLayout.setPadding(horizontalPadding, 0, horizontalPadding, 0);

        TextInputEditText input = new TextInputEditText(inputLayout.getContext());
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(40)});
        input.setText(AppPreferencesManager.getBranchName(this));
        inputLayout.addView(input, new TextInputLayout.LayoutParams(
                TextInputLayout.LayoutParams.MATCH_PARENT,
                TextInputLayout.LayoutParams.WRAP_CONTENT
        ));

        AlertDialog editor = new AlertDialog.Builder(this)
                .setTitle("Nombre del local")
                .setMessage("Este nombre aparece bajo el título de la pantalla principal.")
                .setView(inputLayout)
                .setPositiveButton("Guardar", null)
                .setNegativeButton("Cancelar", null)
                .create();
        editor.setOnShowListener(ignored ->
                editor.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
                    String branchName = input.getText() == null
                            ? ""
                            : input.getText().toString().trim();
                    if (branchName.isEmpty()) {
                        inputLayout.setError("Escribe un nombre para continuar.");
                        return;
                    }
                    AppPreferencesManager.setBranchName(this, branchName);
                    tvBranchName.setText(branchName);
                    branchSummary.setText(branchName);
                    editor.dismiss();
                }));
        editor.show();
    }

    private void showHomeShortcutsEditor(TextView shortcutsSummary) {
        String[] keys = {
                AppPreferencesManager.SHORTCUT_PRODUCTS,
                AppPreferencesManager.SHORTCUT_DOCUMENTS,
                AppPreferencesManager.SHORTCUT_REPORTS,
                AppPreferencesManager.SHORTCUT_WASTE,
                AppPreferencesManager.SHORTCUT_INCOMING,
                AppPreferencesManager.SHORTCUT_OUTGOING,
                AppPreferencesManager.SHORTCUT_SETTINGS,
                AppPreferencesManager.SHORTCUT_HELP,
                AppPreferencesManager.SHORTCUT_PRICE_LOOKUP
        };
        String[] labels = {
                "Productos", "Salidas", "Reportes financieros", "Mermas",
                "Entrada nueva", "Salida nueva", "Configuración", "Ayuda",
                "Consulta de precios"
        };
        Set<String> visible = AppPreferencesManager.getVisibleShortcuts(this);
        boolean[] checked = new boolean[keys.length];
        for (int i = 0; i < keys.length; i++) {
            checked[i] = visible.contains(keys[i]);
        }

        AlertDialog editor = new AlertDialog.Builder(this)
                .setTitle("Accesos de inicio")
                .setMultiChoiceItems(labels, checked,
                        (dialog, which, isChecked) -> checked[which] = isChecked)
                .setPositiveButton("Guardar", null)
                .setNegativeButton("Cancelar", null)
                .create();
        editor.setOnShowListener(ignored ->
                editor.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
                    Set<String> selected = new HashSet<>();
                    for (int i = 0; i < keys.length; i++) {
                        if (checked[i]) selected.add(keys[i]);
                    }
                    if (selected.isEmpty()) {
                        new AlertDialog.Builder(this)
                                .setMessage("Deja al menos un acceso visible en la pantalla principal.")
                                .setPositiveButton("Entendido", null)
                                .show();
                        return;
                    }

                    AppPreferencesManager.setVisibleShortcuts(this, selected);
                    applyHomePreferences();
                    int count = selected.size();
                    shortcutsSummary.setText(count + (count == 1
                            ? " acceso visible"
                            : " accesos visibles"));
                    editor.dismiss();
                }));
        editor.show();
    }

    private void confirmResetPreferences() {
        new AlertDialog.Builder(this)
                .setTitle("Restablecer preferencias")
                .setMessage("Se restaurarán el tema del dispositivo, el nombre predeterminado y todos los accesos.")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Restablecer", (dialog, which) -> {
                    AppPreferencesManager.reset(this);
                    AppThemeManager.setTheme(this, AppThemeManager.THEME_SYSTEM);
                    applyHomePreferences();
                })
                .show();
    }

    /** Muestra un diálogo de ayuda con las funciones principales de la app. */
    private void showAyudaDialog() {
        new AlertDialog.Builder(this)
                .setTitle("Ayuda y soporte")
                .setMessage(
                        "GUÍA RÁPIDA:\n\n" +
                        "PRODUCTOS: Consulta y edita el inventario completo.\n\n" +
                        "ENTRADA NUEVA: Agrega un nuevo producto con su stock inicial.\n\n" +
                        "SALIDA NUEVA: Registra el despacho de unidades y descuenta el stock.\n\n" +
                        "MOVIMIENTOS: Consulta entradas, salidas y mermas.\n\n" +
                        "SALIDAS: Consulta los despachos registrados.\n\n" +
                        "MERMAS: Consulta pérdidas y daños de inventario.\n\n" +
                        "CONSULTA DE PRECIOS: Escanea el código de un producto registrado para ver su precio y stock.\n\n" +
                        "Para soporte técnico, contacta al administrador del sistema."
                )
                .setPositiveButton("Entendido", null)
                .show();
    }
}
