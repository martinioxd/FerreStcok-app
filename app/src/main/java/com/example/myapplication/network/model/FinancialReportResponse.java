package com.example.myapplication.network.model;

import java.util.List;

public class FinancialReportResponse {
    public String from;
    public String to;
    public long grossSales;
    public long netSales;
    public long vatCollected;
    public long totalCosts;
    public long gatewayFees;
    public long netProfit;
    public double profitMargin;
    public int orderCount;
    public List<DailyBreakdown> dailyBreakdown;
    public List<Transaction> transactions;

    public static class DailyBreakdown {
        public String date;
        public long grossSales;
        public long netProfit;
        public long vatCollected;
    }

    public static class Transaction {
        public String date;
        public String transactionId;
        public String detail;
        public long grossSales;
        public long netSales;
        public long vatCollected;
        public long totalCosts;
        public long gatewayFees;
        public long netProfit;
    }
}
