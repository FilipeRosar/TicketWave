import type { CheckoutOrder } from '../interfaces/checkout';
import { NgTemplateOutlet } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, OnInit, signal } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { ThemeToggle } from '../theme/theme-toggle';
import { AuthSession } from '../auth/auth-session';
import { ParticipantProfilePage } from '../profile/participant-profile-page';

@Component({
  selector: 'app-account-page',
  imports: [NgTemplateOutlet, RouterLink, ParticipantProfilePage, ThemeToggle],
  templateUrl: './account-page.html',
  styleUrl: './account-page.css',
})
export class AccountPage implements OnInit {
  private readonly router = inject(Router);
  protected readonly session = inject(AuthSession);
  protected readonly busy = signal(false);
  protected readonly error = signal('');

  protected readonly orderId = inject(ActivatedRoute).snapshot.queryParamMap.get('pedido');
  protected readonly order = signal<CheckoutOrder | null>(null);
  protected readonly orderError = signal('');
  protected readonly orderLoading = signal(false);
  protected readonly orderLabels = { PENDING: 'Aguardando pagamento', PAID: 'Pagamento confirmado',
    CANCELED: 'Pagamento cancelado', EXPIRED: 'Checkout expirado' };

  ngOnInit(): void {
    if (this.session.user() && this.orderId) void this.loadOrder(this.orderId);
  }

  protected async loadOrder(id: string): Promise<void> {
    this.orderLoading.set(true);
    this.orderError.set('');
    try {
      this.order.set(await this.session.getCheckoutOrder(id));
    } catch {
      this.orderError.set('Não foi possível consultar este pedido.');
    } finally {
      this.orderLoading.set(false);
    }
  }

  protected async logout(): Promise<void> {
    if (this.busy()) return;
    this.busy.set(true);
    this.error.set('');
    try {
      await this.session.logout();
      await this.router.navigateByUrl('/');
    } catch (error) {
      const message = error instanceof HttpErrorResponse ? error.error?.message : undefined;
      this.error.set(typeof message === 'string' ? message : 'Não foi possível sair da conta. Tente novamente.');
    } finally {
      this.busy.set(false);
    }
  }
}
