const fs = require('node:fs');
const path = require('node:path');
const Database = require('node:sqlite').DatabaseSync;

function createOrderStore(databasePath) {
  if (databasePath !== ':memory:') {
    fs.mkdirSync(path.dirname(databasePath), { recursive: true });
  }
  const db = new Database(databasePath);
  db.exec('PRAGMA journal_mode = WAL;');
  db.exec(`
    CREATE TABLE IF NOT EXISTS orders (
      transaction_id TEXT PRIMARY KEY,
      amount INTEGER NOT NULL CHECK (amount > 0),
      cost INTEGER NOT NULL DEFAULT 0 CHECK (cost >= 0),
      subject TEXT NOT NULL,
      status TEXT NOT NULL CHECK (status IN ('PENDING', 'PAID', 'CREATE_FAILED')),
      stock_deducted INTEGER NOT NULL DEFAULT 0 CHECK (stock_deducted IN (0, 1)),
      payment_id TEXT UNIQUE,
      payment_url TEXT,
      created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
      paid_at TEXT
    )
  `);
  const columns = new Set(db.prepare('PRAGMA table_info(orders)').all().map((column) => column.name));
  if (!columns.has('cost')) {
    db.exec('ALTER TABLE orders ADD COLUMN cost INTEGER NOT NULL DEFAULT 0 CHECK (cost >= 0)');
  }
  if (!columns.has('payment_url')) {
    db.exec('ALTER TABLE orders ADD COLUMN payment_url TEXT');
  }
  if (!columns.has('stock_deducted')) {
    db.exec('ALTER TABLE orders ADD COLUMN stock_deducted INTEGER NOT NULL DEFAULT 0 CHECK (stock_deducted IN (0, 1))');
  }
  db.exec(`
    DELETE FROM orders
    WHERE LOWER(status) IN ('cancelled', 'canceled', 'rejected', 'anulada', 'anulado', 'cancelado', 'cancelada')
  `);

  const insertOrder = db.prepare(`
    INSERT INTO orders (transaction_id, amount, subject, status)
    VALUES (@transactionId, @amount, @subject, 'PENDING')
  `);
  const updatePaymentDetails = db.prepare(`
    UPDATE orders SET payment_id = ?, payment_url = ?
    WHERE transaction_id = ? AND status = 'PENDING'
  `);
  const updatePaymentId = db.prepare(`
    UPDATE orders SET payment_id = ? WHERE transaction_id = ? AND status = 'PENDING'
  `);
  const retryFailed = db.prepare(`
    UPDATE orders SET status = 'PENDING' WHERE transaction_id = ? AND status = 'CREATE_FAILED'
  `);
  const markFailed = db.prepare(`
    UPDATE orders SET status = 'CREATE_FAILED' WHERE transaction_id = ? AND status = 'PENDING'
  `);
  const findByPaymentId = db.prepare('SELECT * FROM orders WHERE payment_id = ?');
  const findByTransactionId = db.prepare('SELECT * FROM orders WHERE transaction_id = ?');
  const markPaid = db.prepare(`
    UPDATE orders SET status = 'PAID', paid_at = CURRENT_TIMESTAMP, stock_deducted = 1
    WHERE payment_id = ? AND status = 'PENDING' AND stock_deducted = 0
  `);
  const deleteNonPaidOrder = db.prepare(`
    DELETE FROM orders WHERE transaction_id = ? AND status != 'PAID'
  `);

  function cancelAndDeleteOrder(transactionId) {
    db.exec('BEGIN IMMEDIATE');
    try {
      const existing = findByTransactionId.get(transactionId);
      if (!existing) {
        db.exec('COMMIT');
        return { found: false, paid: false, deleted: false };
      }
      if (existing.status === 'PAID') {
        db.exec('COMMIT');
        return { found: true, paid: true, deleted: false, stockDeducted: Boolean(existing.stock_deducted) };
      }
      const stockDeducted = Boolean(existing.stock_deducted);
      const result = deleteNonPaidOrder.run(transactionId);
      db.exec('COMMIT');
      return { found: true, paid: false, deleted: result.changes > 0, stockDeducted };
    } catch (error) {
      db.exec('ROLLBACK');
      throw error;
    }
  }

  return {
    createOrder: (order) => insertOrder.run(order),
    setPaymentDetails: (paymentId, paymentUrl, transactionId) =>
      updatePaymentDetails.run(paymentId, paymentUrl, transactionId),
    setPaymentId: (paymentId, transactionId) => updatePaymentId.run(paymentId, transactionId),
    retryFailedOrder: (transactionId) => retryFailed.run(transactionId),
    markCreateFailed: (transactionId) => markFailed.run(transactionId),
    findByPaymentId: (paymentId) => findByPaymentId.get(paymentId),
    findByTransactionId: (transactionId) => findByTransactionId.get(transactionId),
    markPaid: (paymentId) => markPaid.run(paymentId),
    cancelAndDeleteOrder,
    database: db,
    close: () => db.close()
  };
}

module.exports = { createOrderStore };
