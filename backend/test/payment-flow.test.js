const test = require('node:test');
const assert = require('node:assert/strict');
const { createApp } = require('../src/app');
const { createOrderStore } = require('../src/order-store');

const quietLogger = { info() {}, warn() {}, error() {} };
const config = { frontendUrl: 'http://localhost:3001' };

async function withServer(app, run) {
  const server = app.listen(0);
  await new Promise((resolve) => server.once('listening', resolve));
  const address = server.address();
  try {
    await run(`http://127.0.0.1:${address.port}`);
  } finally {
    await new Promise((resolve, reject) => server.close((error) => error ? reject(error) : resolve()));
  }
}

test('crea orden pendiente y responde con el enlace Khipu', async () => {
  const store = createOrderStore(':memory:');
  const app = createApp({
    config,
    store,
    logger: quietLogger,
    khipuService: {
      async createPayment(order) {
        assert.equal(order.amount, 8900);
        assert.equal(order.subject, 'Compra');
        return { payment_id: 'k-1', payment_url: 'https://khipu.com/pay/k-1' };
      }
    }
  });

  try {
    await withServer(app, async (baseUrl) => {
      const response = await fetch(`${baseUrl}/api/payments/khipu/create`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ amount: 8900, subject: ' Compra ' })
      });
      const body = await response.json();
      assert.equal(response.status, 201);
      assert.equal(body.payment_id, 'k-1');
      assert.ok(body.transaction_id);
      assert.equal(store.findByTransactionId(body.transaction_id).status, 'PENDING');

      const invalid = await fetch(`${baseUrl}/api/payments/khipu/create`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ amount: 89.9, subject: 'Compra' })
      });
      assert.equal(invalid.status, 400);
    });
  } finally {
    store.close();
  }
});

test('reintentar el mismo transaction_id reutiliza el pago Khipu existente', async () => {
  const store = createOrderStore(':memory:');
  let createCalls = 0;
  const app = createApp({
    config,
    store,
    logger: quietLogger,
    khipuService: {
      async createPayment() {
        createCalls += 1;
        return { payment_id: 'k-idempotent', payment_url: 'https://khipu.com/pay/once' };
      }
    }
  });

  try {
    await withServer(app, async (baseUrl) => {
      const request = () => fetch(`${baseUrl}/api/payments/khipu/create`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          amount: 8900,
          subject: 'Venta',
          transaction_id: 'local-tx-1'
        })
      });

      const first = await request();
      const firstBody = await first.json();
      const retry = await request();
      const retryBody = await retry.json();

      assert.equal(first.status, 201);
      assert.equal(retry.status, 200);
      assert.equal(firstBody.payment_id, retryBody.payment_id);
      assert.equal(firstBody.payment_url, retryBody.payment_url);
      assert.equal(createCalls, 1);
    });
  } finally {
    store.close();
  }
});

test('el retorno de pago enlaza con el esquema registrado por Android', async () => {
  const store = createOrderStore(':memory:');
  const app = createApp({
    config,
    store,
    logger: quietLogger,
    khipuService: {}
  });

  try {
    await withServer(app, async (baseUrl) => {
      const response = await fetch(`${baseUrl}/pago/exitoso?tx=tx-return`);
      const body = await response.text();
      assert.equal(response.status, 200);
      assert.ok(body.includes('ferrestock://payment/exitoso?tx=tx-return'));
    });
  } finally {
    store.close();
  }
});

test('webhook solo marca PAID si Khipu confirma estado, monto e ID de transacción', async () => {
  const store = createOrderStore(':memory:');
  const transactionId = 'tx-valid';
  store.createOrder({ transactionId, amount: 12000, subject: 'Orden' });
  store.setPaymentId('k-2', transactionId);
  const app = createApp({
    config,
    store,
    logger: quietLogger,
    khipuService: {
      async getPaymentById() {
        return { status: 'done', amount: 12000, transaction_id: transactionId };
      }
    }
  });

  try {
    await withServer(app, async (baseUrl) => {
      const response = await fetch(`${baseUrl}/api/payments/khipu/webhook`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ payment_id: 'k-2', api_version: '3.0' })
      });
      assert.equal(response.status, 200);
      await new Promise((resolve) => setTimeout(resolve, 30));
      assert.equal(store.findByPaymentId('k-2').status, 'PAID');
    });
  } finally {
    store.close();
  }
});

test('el webhook no marca pagada una orden si el monto verificado no coincide', async () => {
  const store = createOrderStore(':memory:');
  store.createOrder({ transactionId: 'tx-mismatch', amount: 12000, subject: 'Orden' });
  store.setPaymentId('k-3', 'tx-mismatch');
  const app = createApp({
    config,
    store,
    logger: quietLogger,
    khipuService: {
      async getPaymentById() {
        return { status: 'done', amount: 1, transaction_id: 'tx-mismatch' };
      }
    }
  });

  try {
    await withServer(app, async (baseUrl) => {
      const response = await fetch(`${baseUrl}/api/payments/khipu/webhook`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ payment_id: 'k-3' })
      });
      assert.equal(response.status, 200);
      await new Promise((resolve) => setTimeout(resolve, 30));
      assert.equal(store.findByPaymentId('k-3').status, 'PENDING');
    });
  } finally {
    store.close();
  }
});
