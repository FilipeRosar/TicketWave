import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';

import type { CheckoutBatch, CheckoutOrder, CheckoutRequest } from '../interfaces/checkout';

@Injectable({ providedIn: 'root' })
export class StripeApi {
  private readonly http = inject(HttpClient);

  batches(token: string, id: string) {
    return firstValueFrom(this.http.get<CheckoutBatch[]>(`/v1/api/event/${encodeURIComponent(id)}/batches`, this.headers(token)));
  }

  checkout(token: string, request: CheckoutRequest) {
    return firstValueFrom(this.http.post<{ url: string; orderId: string }>('/v1/api/orders/checkout', request, this.headers(token)));
  }

  order(token: string, id: string) {
    return firstValueFrom(this.http.get<CheckoutOrder>(`/v1/api/orders/${encodeURIComponent(id)}`, this.headers(token)));
  }

  onboarding(token: string, id: string) {
    return firstValueFrom(this.http.post<{ url: string }>(
      `/v1/api/organizations/${encodeURIComponent(id)}/receiving/onboarding`, {}, this.headers(token),
    ));
  }

  private headers(token: string) {
    return { headers: { Authorization: 'Bearer ' + token } };
  }
}
