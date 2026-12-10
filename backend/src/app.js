const crypto = require('node:crypto');
const express = require('express');
const {
  createFinancialReportService,
  validDateRange,
  createCsv
} = require('./financial-report-service');

function createApp({ config, store, khipuService, logger = console }) {
  const app = express();
  app.get('/checkout', (req, res) => {
    res.send(`<!DOCTYPE html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"></head>
    <body style="font-family:sans-serif;padding:20px;text-align:center">
      <h2>Pagar con Khipu - FerreStock</h2>
      <input id="amt" type="number" value="5000" style="padding:10px;width:90%;margin:8px 0"><br>
      <input id="sub" value="Compra en FerreStock" style="padding:10px;width:90%;margin:8px 0"><br>
      <button onclick="pagar()" style="padding:14px 24px;background:#5e35b1;color:#fff;border:0;border-radius:8px;font-size:16px">Pagar ahora</button>
      <script>async function pagar(){
        const r = await fetch('/api/payments/khipu/create',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({amount:+amt.value,subject:sub.value})});
        const d = await r.json(); if(d.payment_url) location.href = d.payment_url;
      }</script>
    </body></html>`);
  });

  const reports = createFinancialReportService(
    store.database,
    config.paymentGatewayFeePercent === undefined ? 1.49 : config.paymentGatewayFeePercent
  );
  app.disable('x-powered-by');
  app.use(express.json({ limit: '16kb' }));

  app.use((req, res, next) => {
    const origin = req.get('origin');
    if (origin && origin === config.frontendUrl) {
      res.set('Access-Control-Allow-Origin', origin);
      res.set('Vary', 'Origin');
      res.set('Access-Control-Allow-Headers', 'Content-Type');
      res.set('Access-Control-Allow-Methods', 'GET, POST, OPTIONS');
    }
    if (req.method === 'OPTIONS') return res.sendStatus(204);
    return next();
  });

  app.get('/health', (_req, res) => res.json({ status: 'ok' }));

  app.get('/api/reports/summary', (req, res) => {
    const { from, to } = req.query;
    if (!validDateRange(from, to)) {
      return res.status(400).json({
        error: 'Indica un rango válido con from y to en formato YYYY-MM-DD.'
      });
    }
    return res.json(reports.getSummary(from, to));
  });

  app.get('/api/reports/export', (req, res) => {
    const { from, to } = req.query;
    if (!validDateRange(from, to)) {
      return res.status(400).json({
        error: 'Indica un rango válido con from y to en formato YYYY-MM-DD.'
      });
    }
    const csv = createCsv(reports.getTransactions(from, to));
    res.set('Content-Type', 'text/csv; charset=utf-8');
    res.set('Content-Disposition', `attachment; filename="reporte-ventas-${from}-${to}.csv"`);
    return res.send(csv);
  });

  app.post('/api/payments/khipu/create', async (req, res) => {
    const { amount, subject, transaction_id: requestedTransactionId } = req.body || {};
    if (!Number.isSafeInteger(amount) || amount <= 0 ||
      typeof subject !== 'string' || subject.trim().length < 1 || subject.trim().length > 255 ||
      (requestedTransactionId !== undefined && !validTransactionId(requestedTransactionId))) {
      return res.status(400).json({
        error: 'Solicitud inválida: amount debe ser un entero CLP positivo, subject debe tener 1-255 caracteres y transaction_id debe ser válido.'
      });
    }

    const transactionId = requestedTransactionId || crypto.randomUUID();
    const normalizedSubject = subject.trim();
    const storedOrder = store.findByTransactionId(transactionId);
    if (storedOrder) {
      if (storedOrder.amount !== amount || storedOrder.subject !== normalizedSubject) {
        return res.status(409).json({
          error: 'El identificador de transacción ya existe con otros datos.'
        });
      }
      if (storedOrder.payment_id && storedOrder.payment_url) {
        return res.status(200).json({
          transaction_id: transactionId,
          payment_url: storedOrder.payment_url,
          payment_id: storedOrder.payment_id
        });
      }
      if (storedOrder.status === 'CREATE_FAILED') {
        store.retryFailedOrder(transactionId);
      } else {
        return res.status(409).json({
          error: 'La creación de este pago ya está en curso.',
          transaction_id: transactionId
        });
      }
    } else {
      store.createOrder({
        transactionId,
        amount,
        subject: normalizedSubject
      });
    }

    try {
      const payment = await khipuService.createPayment({
        transactionId,
        amount,
        subject: normalizedSubject
      });
      store.setPaymentDetails(payment.payment_id, payment.payment_url, transactionId);
      return res.status(201).json({
        transaction_id: transactionId,
        payment_url: payment.payment_url,
        payment_id: payment.payment_id
      });
    } catch (error) {
      store.markCreateFailed(transactionId);
      logger.error('No se pudo crear el pago Khipu.', { transactionId, error: error.message });
      return res.status(502).json({ error: 'No fue posible iniciar el pago con Khipu.' });
    }
  });

  app.post('/api/payments/khipu/webhook', (req, res) => {
    const paymentId = req.body?.payment_id;
    res.sendStatus(200);
    if (typeof paymentId !== 'string' || !paymentId) {
      logger.warn('Webhook Khipu sin payment_id; se responde 200 y no se procesa.');
      return;
    }

    setImmediate(() => {
      verifyAndUpdatePayment(paymentId, { store, khipuService, logger })
        .catch((error) => logger.error('Error verificando notificación Khipu.', {
          paymentId,
          error: error.message
        }));
    });
  });

  app.post('/api/sales/:id/cancel', (req, res) => {
    const transactionId = validTransactionId(req.params.id);
    if (!transactionId) {
      return res.status(400).json({ error: 'Identificador de transacción inválido.' });
    }
    const outcome = store.cancelAndDeleteOrder(transactionId);
    if (!outcome.found) {
      return res.status(404).json({ error: 'Venta no encontrada.' });
    }
    if (outcome.paid) {
      return res.status(409).json({ error: 'No se puede cancelar una venta ya pagada.' });
    }
    logger.info('Venta cancelada y eliminada de la base de datos.', {
      transactionId,
      stockDeducted: outcome.stockDeducted
    });
    return res.json({
      cancelled: true,
      transaction_id: transactionId,
      stock_deducted: outcome.stockDeducted
    });
  });

  app.get('/api/payments/:transactionId', async (req, res) => {
    let order = store.findByTransactionId(req.params.transactionId);
    if (!order) return res.status(404).json({ error: 'Orden no encontrada.' });

    if (order.status === 'PENDING' && order.payment_id) {
      try {
        await verifyAndUpdatePayment(order.payment_id, { store, khipuService, logger });
        order = store.findByTransactionId(req.params.transactionId);
        if (!order) {
          return res.json({
            transaction_id: req.params.transactionId,
            status: 'REJECTED'
          });
        }
      } catch (error) {
        logger.warn('No se pudo consultar Khipu en vivo al verificar estado.', {
          transactionId: req.params.transactionId,
          error: error.message
        });
      }
    }

    return res.json({
      transaction_id: order.transaction_id,
      amount: order.amount,
      subject: order.subject,
      status: order.status
    });
  });

  app.get('/pago/exitoso', (req, res) => {
    const tx = validTransactionId(req.query.tx);
    if (!tx) return res.status(400).type('text').send('Identificador de transacción inválido.');
    return res.type('html').send(returnPage(
      'Pago recibido',
      'Recibimos tu retorno. Estamos verificando el pago con Khipu.',
      'exitoso',
      tx
    ));
  });
  app.get('/pago/cancelado', (req, res) => {
    const tx = validTransactionId(req.query.tx);
    if (!tx) return res.status(400).type('text').send('Identificador de transacción inválido.');
    return res.type('html').send(returnPage(
      'Pago no completado',
      'El pago no se completó. Puedes volver a la aplicación e intentarlo nuevamente.',
      'cancelado',
      tx
    ));
  });

  app.use((error, _req, res, _next) => {
    logger.error('Error inesperado en la solicitud.', { error: error.message });
    if (res.headersSent) return;
    return res.status(error.type === 'entity.parse.failed' ? 400 : 500)
      .json({ error: error.type === 'entity.parse.failed' ? 'JSON inválido.' : 'Error interno.' });
  });
  return app;
}

async function verifyAndUpdatePayment(paymentId, { store, khipuService, logger }) {
  const order = store.findByPaymentId(paymentId);
  if (!order) {
    logger.warn('Notificación Khipu para una orden desconocida.', { paymentId });
    return;
  }

  const payment = await khipuService.getPaymentById(paymentId);
  const status = typeof payment.status === 'string'
    ? payment.status.toLowerCase()
    : '';
  if (['rejected', 'expired', 'cancelled', 'canceled'].includes(status)) {
    const outcome = store.cancelAndDeleteOrder(order.transaction_id);
    if (outcome.deleted) {
      logger.info('Pago Khipu rechazado o cancelado; orden eliminada.', {
        paymentId,
        transactionId: order.transaction_id,
        status
      });
    }
    return;
  }
  if (status !== 'done') {
    logger.info('Pago Khipu aún no está completado.', { paymentId, status: payment.status });
    return;
  }
  if (payment.amount !== order.amount || payment.transaction_id !== order.transaction_id) {
    logger.error('Pago Khipu no coincide con la orden; no se marca como pagada.', {
      paymentId,
      expectedTransactionId: order.transaction_id,
      expectedAmount: order.amount
    });
    return;
  }

  const result = store.markPaid(paymentId);
  if (result.changes === 1) {
    logger.info('Pago Khipu confirmado.', { paymentId, transactionId: order.transaction_id });
  }
}

function validTransactionId(value) {
  return typeof value === 'string' && /^[A-Za-z0-9_-]{1,128}$/.test(value) ? value : null;
}

function returnPage(title, message, result, transactionId) {
  const safeTitle = escapeHtml(title);
  const safeMessage = escapeHtml(message);
  const deepLink = `ferrestock://payment/${result}?tx=${encodeURIComponent(transactionId)}`;
  const safeDeepLink = escapeHtml(deepLink);
  return `<!doctype html>
<html lang="es"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>${safeTitle}</title><main><h1>${safeTitle}</h1><p>${safeMessage}</p>
<a href="${safeDeepLink}">Volver a Ferre Stock</a></main>
<script>window.setTimeout(() => { window.location.href = '${safeDeepLink}'; }, 100);</script>
<style>body{font:16px system-ui,sans-serif;margin:0;background:#f4f7f8;color:#18323a}
main{max-width:36rem;margin:12vh auto;padding:2rem;background:white;border-radius:1rem;
box-shadow:0 8px 32px #15343a18}h1{color:#087f72}</style></html>`;
}

function escapeHtml(value) {
  return String(value)
    .split('&').join('&amp;')
    .split('<').join('&lt;')
    .split('>').join('&gt;')
    .split('"').join('&quot;')
    .split("'").join('&#39;');
}

module.exports = { createApp, verifyAndUpdatePayment };

