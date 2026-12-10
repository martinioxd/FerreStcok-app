const { loadConfig } = require('./config');
const { createApp } = require('./app');
const { createOrderStore } = require('./order-store');
const { KhipuService } = require('./khipu-service');

function start() {
  const config = loadConfig();
  const store = createOrderStore(config.databasePath);
  const khipuService = new KhipuService(config);
  const app = createApp({ config, store, khipuService });
  const server = app.listen(config.port, () => {
    console.info(`Backend de pagos escuchando en el puerto ${config.port}.`);
  });

  const shutdown = () => {
    server.close(() => {
      store.close();
      process.exit(0);
    });
  };
  process.on('SIGINT', shutdown);
  process.on('SIGTERM', shutdown);
}

try {
  start();
} catch (error) {
  console.error(`No se pudo iniciar el backend: ${error.message}`);
  process.exitCode = 1;
}
