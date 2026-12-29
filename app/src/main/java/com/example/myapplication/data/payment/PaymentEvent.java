package com.example.myapplication.data.payment;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class PaymentEvent {

    private final String externalPaymentId;
    private final PaymentEventStatus status;
    private final PaymentEventSource source;
    private final long occurredAt;
    private final List<PaymentEventItem> items;

    public PaymentEvent(
            String externalPaymentId,
            PaymentEventStatus status,
            PaymentEventSource source,
            long occurredAt,
            List<PaymentEventItem> items) {
        if (externalPaymentId == null || externalPaymentId.trim().isEmpty()) {
            throw new IllegalArgumentException("El identificador externo del pago es obligatorio.");
        }
        if (status == null) {
            throw new IllegalArgumentException("El estado del pago es obligatorio.");
        }
        if (source == null) {
            throw new IllegalArgumentException("La fuente del pago es obligatoria.");
        }
        if (items == null || items.isEmpty()) {
            throw new IllegalArgumentException("El pago debe incluir al menos un producto.");
        }

        this.externalPaymentId = externalPaymentId.trim();
        this.status = status;
        this.source = source;
        this.occurredAt = occurredAt;
        this.items = Collections.unmodifiableList(new ArrayList<>(items));
    }

    public String getExternalPaymentId() {
        return externalPaymentId;
    }

    public PaymentEventStatus getStatus() {
        return status;
    }

    public PaymentEventSource getSource() {
        return source;
    }

    public long getOccurredAt() {
        return occurredAt;
    }

    public List<PaymentEventItem> getItems() {
        return items;
    }
}
