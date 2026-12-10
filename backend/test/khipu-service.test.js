const test = require('node:test');
const assert = require('node:assert/strict');
const { KhipuService, cleanPaymentId } = require('../src/khipu-service');

test('createPayment envía contrato v3 CLP y devuelve los datos del proveedor', async () => {
  let request;
  const service = new KhipuService({
    apiKey: 'test-key',
    frontendUrl: 'https://api.example',
    publicBaseUrl: 'https://api.example',
    fetchImpl: async (url, options) => {
      request = { url, options };
      return Response.json({ payment_id: 'p-123', payment_url: 'https://khipu.com/pay/123' });
    }
  });

  const payment = await service.createPayment({
    amount: 12500,
    subject: 'Orden de prueba',
    transactionId: 'order-123'
  });

  assert.deepEqual(payment, {
    payment_id: 'p-123',
    payment_url: 'https://khipu.com/pay/123'
  });
  assert.equal(request.url, 'https://khipu.com/api/3.0/payments');
  assert.equal(request.options.method, 'POST');
  assert.equal(request.options.headers['x-api-key'], 'test-key');
  assert.equal(request.options.headers['Content-Type'], 'application/json');
  assert.deepEqual(JSON.parse(request.options.body), {
    amount: 12500,
    currency: 'CLP',
    subject: 'Orden de prueba',
    transaction_id: 'order-123',
    return_url: 'https://api.example/pago/exitoso?tx=order-123',
    cancel_url: 'https://api.example/pago/cancelado?tx=order-123',
    notify_url: 'https://api.example/api/payments/khipu/webhook',
    notify_api_version: '3.0'
  });
});

test('getPaymentById normaliza URLs/prefijos y consulta solo el ID', async () => {
  let requestedUrl;
  const service = new KhipuService({
    apiKey: 'test-key',
    frontendUrl: 'https://api.example',
    publicBaseUrl: 'https://api.example',
    fetchImpl: async (url) => {
      requestedUrl = url;
      return Response.json({ payment_id: 'payment-456', status: 'pending' });
    }
  });

  await service.getPaymentById('https://khipu.com/api/3.0/payments/payment-456?ignored=yes');
  assert.equal(requestedUrl, 'https://khipu.com/api/3.0/payments/payment-456');
  assert.equal(cleanPaymentId('/api/3.0/payments/payment-456'), 'payment-456');
  assert.equal(cleanPaymentId('https://khipu.com/api/payments/'), 'payments');
});
