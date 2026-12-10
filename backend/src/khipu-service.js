const KHIPU_BASE_URL = 'https://payment-api.khipu.com';

class KhipuApiError extends Error {
  constructor(message, statusCode) {
    super(message);
    this.name = 'KhipuApiError';
    this.statusCode = statusCode;
  }
}

function cleanPaymentId(paymentId) {
  if (typeof paymentId !== 'string' || paymentId.trim() === '') {
    throw new TypeError('paymentId debe ser un identificador no vacÃ­o.');
  }

  let candidate = paymentId.trim();
  try {
    if (/^https?:\/\//i.test(candidate)) {
      candidate = new URL(candidate).pathname;
    }
  } catch {
    throw new TypeError('paymentId no contiene una URL vÃ¡lida.');
  }

  candidate = candidate.split(/[?#]/, 1)[0].replace(/\/+$/, '').split('/').pop();
  if (!candidate || !/^[A-Za-z0-9_-]+$/.test(candidate)) {
    throw new TypeError('paymentId no contiene un identificador vÃ¡lido.');
  }
  return candidate;
}

class KhipuService {
  constructor({ apiKey, frontendUrl, publicBaseUrl, fetchImpl = globalThis.fetch }) {
    if (!apiKey) throw new Error('KHIPU_API_KEY es obligatoria.');
    if (typeof fetchImpl !== 'function') throw new Error('El entorno no dispone de fetch.');
    this.apiKey = apiKey;
    this.frontendUrl = frontendUrl.replace(/\/+$/, '');
    this.publicBaseUrl = publicBaseUrl.replace(/\/+$/, '');
    this.fetch = fetchImpl;
  }

  async request(url, options) {
    const response = await this.fetch(url, {
      ...options,
      headers: {
        'Content-Type': 'application/json',
        'x-api-key': this.apiKey,
        ...options.headers
      },
      signal: AbortSignal.timeout(15000)
    });

    const responseBody = await response.text();
    let body;
    try {
      body = responseBody ? JSON.parse(responseBody) : {};
    } catch {
      throw new KhipuApiError('Khipu devolviÃ³ una respuesta JSON invÃ¡lida.', response.status);
    }
    if (!response.ok) {
      const description = body.message || body.error || `HTTP ${response.status}`;
      throw new KhipuApiError(`La API de Khipu rechazÃ³ la solicitud: ${description}`, response.status);
    }
    return body;
  }

  async createPayment({ amount, subject, transactionId }) {
    const roundedAmount = Math.round(amount);
    if (!Number.isSafeInteger(roundedAmount) || roundedAmount <= 0) {
      throw new TypeError('amount debe ser un entero positivo en CLP.');
    }
    if (!subject || !transactionId) {
      throw new TypeError('subject y transactionId son obligatorios.');
    }

    const body = await this.request(`${KHIPU_BASE_URL}/v3/payments`, {
      method: 'POST',
      body: JSON.stringify({
        amount: roundedAmount,
        currency: 'CLP',
        subject,
        transaction_id: transactionId,
        return_url: `${this.publicBaseUrl}/pago/exitoso?tx=${encodeURIComponent(transactionId)}`,
        cancel_url: `${this.publicBaseUrl}/pago/cancelado?tx=${encodeURIComponent(transactionId)}`,
        notify_url: `${this.publicBaseUrl}/api/payments/khipu/webhook`,
        notify_api_version: '3.0'
      })
    });

    if (typeof body.payment_id !== 'string' || typeof body.payment_url !== 'string') {
      throw new KhipuApiError('Khipu no devolviÃ³ payment_id y payment_url vÃ¡lidos.');
    }
    return { payment_id: body.payment_id, payment_url: body.payment_url };
  }

  async getPaymentById(paymentId) {
    const id = cleanPaymentId(paymentId);
    return this.request(`${KHIPU_BASE_URL}/v3/payments/${encodeURIComponent(id)}`, {
      method: 'GET'
    });
  }
}

module.exports = { KhipuService, KhipuApiError, cleanPaymentId };



