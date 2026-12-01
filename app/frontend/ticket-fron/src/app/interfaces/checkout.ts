export interface CheckoutBatch { id: string; name: string; price: number }
export interface CheckoutRequest {
  requestId: string;
  batchId: string;
  quantity: number;
  paymentMethod: 'PIX' | 'CREDIT_CARD';
}
export interface CheckoutOrder { id: string; total: number; status: 'PENDING' | 'PAID' | 'CANCELED' | 'EXPIRED' }
