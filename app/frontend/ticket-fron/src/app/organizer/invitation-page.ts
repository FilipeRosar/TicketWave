import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { AuthSession } from '../auth/auth-session';

@Component({
  selector: 'app-invitation-page',
  imports: [RouterLink],
  template: `
    <main class="invitation">
      <a routerLink="/">← Início</a>
      <h1>Convite para colaborar</h1>
      @if (!valid()) {
        <p role="alert">Link de convite inválido.</p>
      } @else if (!session.user()) {
        <p>Entre com a conta do e-mail indicado pelo organizador.</p>
        <a routerLink="/entrar" [queryParams]="{ convite: 1 }" [fragment]="token">Entrar</a>
        <a routerLink="/cadastro" [queryParams]="{ convite: 1 }" [fragment]="token">Criar conta</a>
      } @else if (accepted()) {
        <p role="status">Convite aceito. Seu vínculo está ativo.</p>
        <a routerLink="/conta">Minha conta</a>
      } @else {
        <p>Você está usando {{ session.user()?.email }}.</p>
        <button type="button" [disabled]="busy()" (click)="accept()">Aceitar convite</button>
        @if (error()) { <p role="alert">{{ error() }}</p> }
        <a routerLink="/conta">Minha conta</a>
      }
    </main>
  `,
  styles: `
    .invitation { width: min(520px, calc(100% - 36px)); margin: 48px auto; padding: 24px;
      background: var(--wave-surface); border: 1px solid var(--wave-line); border-radius: 16px; }
    h1 { margin-block: 14px; font-size: 1.55rem; font-weight: 800; }
    a, button { display: inline-block; margin: 8px 12px 0 0; font-weight: 700; }
    button { cursor: pointer; background: var(--wave-blue); padding: 8px 12px; border-radius: 9px; color: white; }
  `,
})
export class InvitationPage {
  protected readonly session = inject(AuthSession);
  protected readonly token = inject(ActivatedRoute).snapshot.fragment ?? '';
  protected readonly valid = signal(/^[A-Za-z0-9_-]{43}$/.test(this.token));
  protected readonly busy = signal(false);
  protected readonly accepted = signal(false);
  protected readonly error = signal('');

  protected async accept(): Promise<void> {
    if (this.busy() || !this.valid()) return;
    this.busy.set(true);
    this.error.set('');
    try {
      await this.session.acceptOrganizationInvitation(this.token);
      this.accepted.set(true);
    } catch (error) {
      const message = error instanceof HttpErrorResponse ? error.error?.message : undefined;
      this.error.set(typeof message === 'string' ? message : 'Não foi possível aceitar o convite.');
    } finally {
      this.busy.set(false);
    }
  }
}
