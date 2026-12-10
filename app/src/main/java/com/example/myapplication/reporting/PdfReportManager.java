package com.example.myapplication.reporting;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.pdf.PdfDocument;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.BaseColumns;
import android.util.Log;

import androidx.core.content.FileProvider;

import com.example.myapplication.data.local.AppDatabase;
import com.example.myapplication.data.local.dao.PaymentDao;
import com.example.myapplication.data.local.dao.ProductDao;
import com.example.myapplication.data.local.entity.PaymentEntity;
import com.example.myapplication.data.local.entity.ProductEntity;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Currency;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class PdfReportManager {

    private static final String TAG = "PdfReportManager";
    private static final String PREFERENCES_NAME = "pdf_report";
    private static final String KEY_LAST_URI = "last_uri";
    private static final String KEY_LAST_MINUTE = "last_minute";
    private static final String KEY_LAST_FINGERPRINT = "last_fingerprint";
    private static final int PAGE_WIDTH = 595;
    private static final int PAGE_HEIGHT = 842;

    private final Context appContext;
    private final ContentResolver resolver;
    private final SharedPreferences preferences;
    private final ProductDao productDao;
    private final PaymentDao paymentDao;
    private final int userId;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    public PdfReportManager(Context context, int userId) {
        appContext = context.getApplicationContext();
        resolver = appContext.getContentResolver();
        preferences = appContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE);
        AppDatabase database = AppDatabase.getInstance(appContext);
        productDao = database.productDao();
        paymentDao = database.paymentDao();
        this.userId = userId;
    }

    public void generateOrReuse(Callback callback) {
        executor.execute(() -> {
            try {
                ReportSnapshot snapshot = loadSnapshot();
                String fingerprint = fingerprint(snapshot);
                Date emittedAt = new Date();
                String minute = new SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.US)
                        .format(emittedAt);
                Uri savedUri = getSavedUri();
                boolean sameMinute = minute.equals(
                        preferences.getString(KEY_LAST_MINUTE, ""));
                boolean unchanged = fingerprint.equals(
                        preferences.getString(KEY_LAST_FINGERPRINT, ""));
                if (savedUri != null && isReadable(savedUri) && (sameMinute || unchanged)) {
                    callback.onReady(savedUri, true);
                    return;
                }

                String fileName = "FerreStock_Reporte_" + minute + ".pdf";
                Uri existingUri = findExistingDownload(fileName);
                if (existingUri != null && isReadable(existingUri)) {
                    saveLastReport(existingUri, minute, fingerprint);
                    callback.onReady(existingUri, true);
                    return;
                }

                Uri generatedUri = writePdf(snapshot, emittedAt, fileName);
                saveLastReport(generatedUri, minute, fingerprint);
                callback.onReady(generatedUri, false);
            } catch (IOException | RuntimeException error) {
                Log.e(TAG, "No se pudo generar el PDF del reporte.", error);
                callback.onError("No se pudo generar el PDF: " + error.getLocalizedMessage());
            }
        });
    }

    public void loadLastPdf(Callback callback) {
        executor.execute(() -> {
            try {
                Uri uri = getSavedUri();
                if (uri == null || !isReadable(uri)) {
                    throw new FileNotFoundException("No hay un PDF anterior disponible.");
                }
                callback.onReady(uri, true);
            } catch (IOException | RuntimeException error) {
                Log.e(TAG, "No se pudo abrir el último PDF guardado.", error);
                callback.onError(error.getLocalizedMessage() == null
                        ? "No se encontró el último PDF guardado."
                        : error.getLocalizedMessage());
            }
        });
    }

    private ReportSnapshot loadSnapshot() {
        List<ProductEntity> products = productDao.getAllProductsSyncByUser(userId);
        List<PaymentEntity> payments = paymentDao.getAllPaymentsForReport(userId);
        BigDecimal valuation = BigDecimal.ZERO;
        for (ProductEntity product : products) {
            valuation = valuation.add(BigDecimal.valueOf(product.getPrice())
                    .multiply(BigDecimal.valueOf(product.getStock())));
        }
        long roundedValuation = valuation.setScale(0, RoundingMode.HALF_UP).longValueExact();
        long totalPaid = paymentDao.getTotalPaidAmount(userId);
        return new ReportSnapshot(products, payments, roundedValuation, totalPaid);
    }

    private String fingerprint(ReportSnapshot snapshot) {
        StringBuilder values = new StringBuilder();
        values.append(snapshot.totalStockValue).append('|')
                .append(snapshot.totalPaid).append('|');
        for (ProductEntity product : snapshot.products) {
            appendFingerprintValue(values, product.getId());
            appendFingerprintValue(values, product.getName());
            appendFingerprintValue(values, product.getStock());
            appendFingerprintValue(values, product.getPrice());
        }
        for (PaymentEntity payment : snapshot.payments) {
            appendFingerprintValue(values, payment.getTransactionId());
            appendFingerprintValue(values, payment.getSubject());
            appendFingerprintValue(values, payment.getAmount());
            appendFingerprintValue(values, payment.getStatus());
            appendFingerprintValue(values, payment.getUpdatedAt());
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(values.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte value : digest) {
                hex.append(String.format(Locale.US, "%02x", value & 0xff));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException("No está disponible SHA-256.", error);
        }
    }

    private void appendFingerprintValue(StringBuilder target, Object value) {
        String text = value == null ? "" : value.toString();
        target.append(text.length()).append(':').append(text).append('|');
    }

    private Uri writePdf(ReportSnapshot snapshot, Date emittedAt, String fileName)
            throws IOException {
        PdfDocument document = new PdfDocument();
        try {
            new ReportPdfRenderer(document, snapshot, emittedAt).render();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                return writeMediaStorePdf(document, fileName);
            }
            return writeLegacyDownloadPdf(document, fileName);
        } finally {
            document.close();
        }
    }

    private Uri writeMediaStorePdf(PdfDocument document, String fileName) throws IOException {
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, fileName);
        values.put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf");
        values.put(MediaStore.MediaColumns.RELATIVE_PATH, downloadsRelativePath());
        values.put(MediaStore.MediaColumns.IS_PENDING, 1);
        Uri uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
        if (uri == null) {
            throw new IOException("Android no pudo crear el archivo en Descargas.");
        }
        try {
            try (OutputStream output = resolver.openOutputStream(uri, "w")) {
                if (output == null) {
                    throw new IOException("No se pudo escribir el PDF en Descargas.");
                }
                document.writeTo(output);
            }
            ContentValues published = new ContentValues();
            published.put(MediaStore.MediaColumns.IS_PENDING, 0);
            if (resolver.update(uri, published, null, null) != 1) {
                throw new IOException("No se pudo publicar el PDF en Descargas.");
            }
            return uri;
        } catch (IOException error) {
            resolver.delete(uri, null, null);
            throw error;
        } catch (RuntimeException error) {
            resolver.delete(uri, null, null);
            throw error;
        }
    }

    @SuppressWarnings("deprecation")
    private Uri writeLegacyDownloadPdf(PdfDocument document, String fileName) throws IOException {
        File directory = new File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "FerreStock");
        if (!directory.exists() && !directory.mkdirs()) {
            throw new IOException("No se pudo crear la carpeta FerreStock en Descargas.");
        }
        File file = new File(directory, fileName);
        try (FileOutputStream output = new FileOutputStream(file)) {
            document.writeTo(output);
        } catch (IOException error) {
            if (file.exists() && !file.delete()) {
                Log.w(TAG, "No se pudo eliminar el PDF incompleto: " + file.getName());
            }
            throw error;
        }
        return FileProvider.getUriForFile(appContext,
                appContext.getPackageName() + ".fileprovider", file);
    }

    private Uri findExistingDownload(String fileName) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            String[] projection = {BaseColumns._ID};
            String selection = MediaStore.MediaColumns.DISPLAY_NAME + "=? AND "
                    + MediaStore.MediaColumns.RELATIVE_PATH + "=?";
            try (Cursor cursor = resolver.query(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    projection,
                    selection,
                    new String[]{fileName, downloadsRelativePath()},
                    null
            )) {
                if (cursor != null && cursor.moveToFirst()) {
                    long id = cursor.getLong(cursor.getColumnIndexOrThrow(
                            BaseColumns._ID));
                    return ContentUris.withAppendedId(
                            MediaStore.Downloads.EXTERNAL_CONTENT_URI, id);
                }
            }
            return null;
        }

        File directory = new File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "FerreStock");
        File file = new File(directory, fileName);
        return file.isFile()
                ? FileProvider.getUriForFile(appContext,
                        appContext.getPackageName() + ".fileprovider", file)
                : null;
    }

    private String downloadsRelativePath() {
        return Environment.DIRECTORY_DOWNLOADS + "/FerreStock/";
    }

    private Uri getSavedUri() {
        String value = preferences.getString(KEY_LAST_URI, null);
        return value == null || value.trim().isEmpty() ? null : Uri.parse(value);
    }

    private boolean isReadable(Uri uri) {
        try (android.os.ParcelFileDescriptor descriptor =
                     resolver.openFileDescriptor(uri, "r")) {
            return descriptor != null;
        } catch (IOException | SecurityException error) {
            return false;
        }
    }

    private void saveLastReport(Uri uri, String minute, String fingerprint) throws IOException {
        boolean saved = preferences.edit()
                .putString(KEY_LAST_URI, uri.toString())
                .putString(KEY_LAST_MINUTE, minute)
                .putString(KEY_LAST_FINGERPRINT, fingerprint)
                .commit();
        if (!saved) {
            throw new IOException("No se pudo guardar la referencia del último PDF.");
        }
    }

    private static String formatMoney(long amount) {
        NumberFormat format = NumberFormat.getCurrencyInstance(new Locale("es", "CL"));
        format.setCurrency(Currency.getInstance("CLP"));
        format.setMaximumFractionDigits(0);
        format.setMinimumFractionDigits(0);
        return format.format(amount);
    }

    private static String formatMoney(double amount) {
        NumberFormat format = NumberFormat.getCurrencyInstance(new Locale("es", "CL"));
        format.setCurrency(Currency.getInstance("CLP"));
        format.setMaximumFractionDigits(0);
        format.setMinimumFractionDigits(0);
        return format.format(amount);
    }

    private static boolean isPaid(String status) {
        return "PAGADO".equalsIgnoreCase(status)
                || "DONE".equalsIgnoreCase(status)
                || "PAID".equalsIgnoreCase(status);
    }

    private static String readablePaymentStatus(String status) {
        return isPaid(status) ? "PAGADO" : "PENDIENTE";
    }

    public interface Callback {
        void onReady(Uri uri, boolean reused);
        void onError(String message);
    }

    private static final class ReportSnapshot {
        final List<ProductEntity> products;
        final List<PaymentEntity> payments;
        final long totalStockValue;
        final long totalPaid;

        ReportSnapshot(
                List<ProductEntity> products,
                List<PaymentEntity> payments,
                long totalStockValue,
                long totalPaid
        ) {
            this.products = new ArrayList<>(products);
            this.payments = new ArrayList<>(payments);
            this.totalStockValue = totalStockValue;
            this.totalPaid = totalPaid;
        }
    }

    private static final class ReportPdfRenderer {
        private static final float LEFT = 36;
        private static final float CONTENT_WIDTH = PAGE_WIDTH - LEFT * 2;
        private static final float BOTTOM = PAGE_HEIGHT - 42;
        private static final float TABLE_HEADER_HEIGHT = 24;
        private static final float ROW_HEIGHT = 23;

        private final PdfDocument document;
        private final ReportSnapshot snapshot;
        private final Date emittedAt;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private PdfDocument.Page page;
        private Canvas canvas;
        private int pageNumber;
        private float y;

        ReportPdfRenderer(PdfDocument document, ReportSnapshot snapshot, Date emittedAt) {
            this.document = document;
            this.snapshot = snapshot;
            this.emittedAt = emittedAt;
        }

        void render() {
            startPage();
            paint.setColor(Color.rgb(28, 57, 68));
            paint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            paint.setTextSize(19);
            canvas.drawText("ferreStock - Reporte de Inventario y Ventas", LEFT, y, paint);
            y += 24;

            paint.setColor(Color.DKGRAY);
            paint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
            paint.setTextSize(10);
            String emitted = new SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
                    .format(emittedAt);
            canvas.drawText("Emitido: " + emitted, LEFT, y, paint);
            y += 23;

            drawSection("Resumen ejecutivo");
            drawSummaryLine("Cantidad total de productos",
                    Integer.toString(snapshot.products.size()));
            drawSummaryLine("Valorización total del stock",
                    formatMoney(snapshot.totalStockValue));
            drawSummaryLine("Total cobrado con Khipu", formatMoney(snapshot.totalPaid));
            y += 10;

            List<String[]> inventoryRows = new ArrayList<>();
            for (ProductEntity product : snapshot.products) {
                inventoryRows.add(new String[]{
                        safe(product.getName()),
                        Integer.toString(product.getStock()),
                        formatMoney(product.getPrice()),
                        product.getStock() < ProductEntity.LOW_STOCK_THRESHOLD
                                ? "Bajo Stock" : "OK"
                });
            }
            drawTable(
                    "Inventario actual",
                    new String[]{"Producto", "Stock actual", "Precio unitario", "Estado"},
                    new float[]{205, 78, 130, 110},
                    new boolean[]{false, true, true, false},
                    inventoryRows,
                    new String[]{"Sin productos", "", "", ""}
            );

            List<String[]> paymentRows = new ArrayList<>();
            for (PaymentEntity payment : snapshot.payments) {
                String detail = safe(payment.getTransactionId()) + " / "
                        + safe(payment.getSubject());
                paymentRows.add(new String[]{
                        detail,
                        formatMoney(payment.getAmount()),
                        readablePaymentStatus(payment.getStatus())
                });
            }
            drawTable(
                    "Últimas ventas y pagos",
                    new String[]{"ID / Asunto", "Monto CLP", "Estado"},
                    new float[]{305, 125, 93},
                    new boolean[]{false, true, false},
                    paymentRows,
                    new String[]{"Sin pagos registrados", "", ""}
            );
            finishPage();
        }

        private void startPage() {
            pageNumber++;
            PdfDocument.PageInfo pageInfo = new PdfDocument.PageInfo.Builder(
                    PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create();
            page = document.startPage(pageInfo);
            canvas = page.getCanvas();
            canvas.drawColor(Color.WHITE);
            y = 52;
            if (pageNumber > 1) {
                paint.setColor(Color.rgb(28, 57, 68));
                paint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
                paint.setTextSize(10);
                canvas.drawText("ferreStock - Reporte de Inventario y Ventas", LEFT, 31, paint);
                y = 58;
            }
        }

        private void finishPage() {
            paint.setColor(Color.GRAY);
            paint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
            paint.setTextSize(9);
            canvas.drawText("Página " + pageNumber, PAGE_WIDTH - LEFT - 45, PAGE_HEIGHT - 20, paint);
            document.finishPage(page);
        }

        private void drawSection(String title) {
            y += 3;
            paint.setColor(Color.rgb(28, 57, 68));
            paint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            paint.setTextSize(12);
            canvas.drawText(title, LEFT, y + 13, paint);
            y += 22;
        }

        private void drawSummaryLine(String label, String value) {
            paint.setColor(Color.DKGRAY);
            paint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
            paint.setTextSize(10);
            canvas.drawText(label, LEFT + 4, y + 13, paint);
            paint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            float valueWidth = paint.measureText(value);
            canvas.drawText(value, LEFT + CONTENT_WIDTH - valueWidth - 4, y + 13, paint);
            canvas.drawLine(LEFT, y + 19, LEFT + CONTENT_WIDTH, y + 19, paint);
            y += 23;
        }

        private void drawTable(
                String title,
                String[] headers,
                float[] widths,
                boolean[] rightAligned,
                List<String[]> rows,
                String[] emptyRow
        ) {
            drawSection(title);
            drawTableHeader(headers, widths);
            List<String[]> values = rows.isEmpty()
                    ? java.util.Collections.singletonList(emptyRow) : rows;
            for (int rowIndex = 0; rowIndex < values.size(); rowIndex++) {
                if (y + ROW_HEIGHT > BOTTOM) {
                    finishPage();
                    startPage();
                    drawSection(title + " (continuación)");
                    drawTableHeader(headers, widths);
                }
                if (rowIndex % 2 == 1) {
                    paint.setColor(Color.rgb(245, 248, 249));
                    canvas.drawRect(LEFT, y, LEFT + CONTENT_WIDTH, y + ROW_HEIGHT, paint);
                }
                paint.setColor(Color.rgb(55, 65, 70));
                paint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
                paint.setTextSize(9);
                drawCells(values.get(rowIndex), widths, rightAligned, y + 15);
                paint.setColor(Color.rgb(220, 226, 229));
                canvas.drawLine(LEFT, y + ROW_HEIGHT, LEFT + CONTENT_WIDTH,
                        y + ROW_HEIGHT, paint);
                y += ROW_HEIGHT;
            }
            y += 12;
        }

        private void drawTableHeader(String[] headers, float[] widths) {
            paint.setColor(Color.rgb(230, 237, 240));
            canvas.drawRect(LEFT, y, LEFT + CONTENT_WIDTH, y + TABLE_HEADER_HEIGHT, paint);
            paint.setColor(Color.rgb(28, 57, 68));
            paint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            paint.setTextSize(9);
            float x = LEFT;
            for (int i = 0; i < headers.length; i++) {
                canvas.drawText(fit(headers[i], widths[i] - 10), x + 5, y + 16, paint);
                x += widths[i];
            }
            y += TABLE_HEADER_HEIGHT;
        }

        private void drawCells(
                String[] values,
                float[] widths,
                boolean[] rightAligned,
                float baseline
        ) {
            float x = LEFT;
            for (int i = 0; i < values.length; i++) {
                String text = fit(values[i], widths[i] - 10);
                float textX = x + 5;
                if (rightAligned[i]) {
                    textX = x + widths[i] - paint.measureText(text) - 5;
                }
                canvas.drawText(text, textX, baseline, paint);
                x += widths[i];
            }
        }

        private String fit(String value, float maxWidth) {
            String text = safe(value);
            if (paint.measureText(text) <= maxWidth) return text;
            String suffix = "...";
            int end = text.length();
            while (end > 0 && paint.measureText(text.substring(0, end) + suffix) > maxWidth) {
                end--;
            }
            return end == 0 ? suffix : text.substring(0, end) + suffix;
        }

        private static String safe(String value) {
            return value == null ? "" : value.replace('\n', ' ').replace('\r', ' ');
        }
    }
}
