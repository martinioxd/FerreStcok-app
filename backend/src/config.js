const path = require('node:path');
require('dotenv').config();

function required(name) {
  const value = process.env[name]?.trim();
  if (!value) {
    throw new Error(`Falta configurar la variable de entorno ${name}.`);
  }
  return value;
}

function baseUrl(name) {
  const value = required(name);
  let url;
  try {
    url = new URL(value);
  } catch {
    throw new Error(`${name} debe ser una URL absoluta.`);
  }
  if (!['http:', 'https:'].includes(url.protocol)) {
    throw new Error(`${name} debe usar HTTP o HTTPS.`);
  }
  return url.toString().replace(/\/+$/, '');
}

function loadConfig() {
  const nodeEnv = process.env.NODE_ENV || 'development';
  const paymentGatewayFeePercent = Number.parseFloat(
    process.env.PAYMENT_GATEWAY_FEE_PERCENT || '1.49'
  );
  const config = {
    apiKey: required('KHIPU_API_KEY'),
    publicBaseUrl: baseUrl('PUBLIC_BASE_URL'),
    frontendUrl: baseUrl('FRONTEND_URL'),
    paymentGatewayFeePercent,
    port: Number.parseInt(process.env.PORT || '3001', 10),
    databasePath: path.resolve(process.env.DATABASE_PATH || './data/payments.sqlite'),
    nodeEnv
  };

  if (!Number.isInteger(config.port) || config.port < 1 || config.port > 65535) {
    throw new Error('PORT debe ser un puerto válido entre 1 y 65535.');
  }
  if (!Number.isFinite(paymentGatewayFeePercent) ||
      paymentGatewayFeePercent < 0 || paymentGatewayFeePercent > 100) {
    throw new Error('PAYMENT_GATEWAY_FEE_PERCENT debe estar entre 0 y 100.');
  }
  if (nodeEnv === 'production' &&
      (!config.publicBaseUrl.startsWith('https://') || !config.frontendUrl.startsWith('https://'))) {
    throw new Error('PUBLIC_BASE_URL y FRONTEND_URL deben usar HTTPS en producción.');
  }
  return config;
}

module.exports = { loadConfig };
