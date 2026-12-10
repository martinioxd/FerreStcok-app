const VAT_DIVISOR = 1.19;

function createFinancialReportService(database, paymentGatewayFeePercent = 1.49) {
  if (!Number.isFinite(paymentGatewayFeePercent) ||
      paymentGatewayFeePercent < 0 || paymentGatewayFeePercent > 100) {
    throw new TypeError('paymentGatewayFeePercent debe estar entre 0 y 100.');
  }

  const queryPaidOrders = database.prepare(`
    SELECT transaction_id, amount, subject, cost, created_at, paid_at
    FROM orders
    WHERE status = 'PAID'
      AND date(paid_at) >= date(?)
      AND date(paid_at) <= date(?)
    ORDER BY paid_at DESC, transaction_id ASC
  `);

  function getTransactions(from, to) {
    return queryPaidOrders.all(from, to).map((order) => {
      const grossSales = Number(order.amount);
      const netSales = Math.round(grossSales / VAT_DIVISOR);
      const totalCosts = Number(order.cost) || 0;
      const gatewayFees = Math.round(grossSales * paymentGatewayFeePercent / 100);
      return {
        date: order.paid_at,
        transactionId: order.transaction_id,
        detail: order.subject,
        grossSales,
        netSales,
        vatCollected: grossSales - netSales,
        totalCosts,
        gatewayFees,
        netProfit: netSales - totalCosts - gatewayFees
      };
    });
  }

  function getSummary(from, to) {
    const transactions = getTransactions(from, to);
    const grossSales = transactions.reduce((sum, order) => sum + order.grossSales, 0);
    const netSales = Math.round(grossSales / VAT_DIVISOR);
    const vatCollected = grossSales - netSales;
    const totalCosts = transactions.reduce((sum, order) => sum + order.totalCosts, 0);
    const gatewayFees = transactions.reduce((sum, order) => sum + order.gatewayFees, 0);
    const netProfit = netSales - totalCosts - gatewayFees;
    const grouped = new Map();

    for (const transaction of transactions) {
      const date = transaction.date.slice(0, 10);
      const current = grouped.get(date) || { date, grossSales: 0, totalCosts: 0, gatewayFees: 0 };
      current.grossSales += transaction.grossSales;
      current.totalCosts += transaction.totalCosts;
      current.gatewayFees += transaction.gatewayFees;
      grouped.set(date, current);
    }

    const dailyBreakdown = Array.from(grouped.values())
      .sort((left, right) => left.date.localeCompare(right.date))
      .map((day) => {
        const dayNetSales = Math.round(day.grossSales / VAT_DIVISOR);
        return {
          date: day.date,
          grossSales: day.grossSales,
          netProfit: dayNetSales - day.totalCosts - day.gatewayFees,
          vatCollected: day.grossSales - dayNetSales
        };
      });

    return {
      from,
      to,
      grossSales,
      netSales,
      vatCollected,
      totalCosts,
      gatewayFees,
      netProfit,
      profitMargin: netSales === 0 ? 0 : (netProfit / netSales) * 100,
      orderCount: transactions.length,
      dailyBreakdown,
      transactions
    };
  }

  return { getSummary, getTransactions };
}

function validDateRange(from, to) {
  const datePattern = /^\d{4}-\d{2}-\d{2}$/;
  if (!datePattern.test(from || '') || !datePattern.test(to || '')) return false;
  const fromDate = new Date(`${from}T00:00:00.000Z`);
  const toDate = new Date(`${to}T00:00:00.000Z`);
  return Number.isFinite(fromDate.getTime()) &&
    Number.isFinite(toDate.getTime()) &&
    fromDate.toISOString().slice(0, 10) === from &&
    toDate.toISOString().slice(0, 10) === to &&
    from <= to;
}

function createCsv(transactions) {
  const fields = [
    ['Fecha', 'date'],
    ['ID Transaccion', 'transactionId'],
    ['Detalle', 'detail'],
    ['Total Bruto', 'grossSales'],
    ['Monto Neto', 'netSales'],
    ['IVA 19%', 'vatCollected'],
    ['Costo', 'totalCosts'],
    ['Comision', 'gatewayFees'],
    ['Ganancia Neta', 'netProfit']
  ];
  const escape = (value) => `"${String(value ?? '').replace(/"/g, '""')}"`;
  const rows = [
    fields.map(([label]) => escape(label)).join(';'),
    ...transactions.map((transaction) =>
      fields.map(([, field]) => escape(transaction[field])).join(';'))
  ];
  return `\uFEFF${rows.join('\r\n')}`;
}

module.exports = { createFinancialReportService, validDateRange, createCsv };
