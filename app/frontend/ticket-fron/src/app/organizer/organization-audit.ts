import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, input, output, signal } from '@angular/core';
import { AuthSession } from '../auth/auth-session';
import type { OrganizationAuditAction, OrganizationAuditPage } from '../interfaces/organization-audit';

@Component({
  selector: 'app-organization-audit',
  imports: [DatePipe],
  template: `
    <section class="audit" aria-labelledby="audit-title">
      <div class="heading">
        <h2 id="audit-title">Histórico administrativo</h2>
        <button type="button" [disabled]="loading()" (click)="load()">
          {{ page() ? 'Atualizar histórico' : 'Consultar histórico' }}
        </button>
      </div>
      @if (loading()) { <p role="status">Carregando histórico…</p> }
      @if (error()) { <p role="alert">{{ error() }}</p> }
      @if (page(); as history) {
        <ul>
          @for (entry of history.content; track entry.id) {
            <li>
              <div class="heading">
                <strong>{{ labels[entry.action] }}</strong>
                <time [attr.datetime]="entry.occurredAt">{{ entry.occurredAt | date:'dd/MM/yyyy HH:mm:ss' }}</time>
              </div>
              <dl>
                <dt>Ator</dt><dd>{{ entry.actorType === 'STRIPE' ? 'Stripe' : entry.actorId }}</dd>
                <dt>Recurso</dt><dd>{{ entry.resourceId }}</dd>
                <dt>Resultado</dt><dd>Concluído</dd>
                @if (entry.newValue) {
                  <dt>Alteração</dt>
                  <dd>
                    @if (entry.previousValue) { {{ stateLabel(entry.previousValue) }} → }
                    {{ stateLabel(entry.newValue) }}
                  </dd>
                }
              </dl>
            </li>
          } @empty {
            <li>Nenhum registro nesta página.</li>
          }
        </ul>
        @if (history.hasPrevious || history.hasNext) {
          <nav class="heading" aria-label="Páginas do histórico">
            <button type="button" [disabled]="loading() || !history.hasPrevious"
              (click)="load(history.pageNumber - 1)">Anterior</button>
            <button type="button" [disabled]="loading() || !history.hasNext"
              (click)="load(history.pageNumber + 1)">Próxima</button>
          </nav>
        }
      }
    </section>
  `,
  styles: `
    .audit { padding: 22px; border-radius: 16px; border: 1px solid var(--wave-line); background: var(--wave-surface); }
    .heading { display: flex; justify-content: space-between; align-items: center; gap: 10px; flex-wrap: wrap; }
    h2 { margin: 0; }
    time { font-size: .875rem; }
    ul { list-style: none; padding: 0; }
    li { border-top: 1px solid var(--wave-line); padding: 12px 0; }
    dl { display: grid; grid-template-columns: auto 1fr; gap: 6px 12px; margin: 8px 0 0; font-size: .875rem; }
    dt { font-weight: 700; }
    dd { margin: 0; overflow-wrap: anywhere; min-width: 0; }
    button { padding: 8px 10px; border: 1px solid var(--wave-line); border-radius: 8px; background: var(--wave-mist); }
  `,
})
export class OrganizationAudit {
  private readonly session = inject(AuthSession);
  readonly organizationId = input.required<string>();
  readonly accessRejected = output<HttpErrorResponse>();
  protected readonly page = signal<OrganizationAuditPage | null>(null);
  protected readonly error = signal('');
  protected readonly loading = signal(false);
  protected readonly labels: Record<OrganizationAuditAction, string> = {
    MEMBER_INVITED: 'Convite emitido',
    MEMBER_JOINED: 'Vínculo ativado',
    MEMBER_ROLE_CHANGED: 'Papel alterado',
    MEMBER_REVOKED: 'Vínculo revogado',
    EVENT_CREATED: 'Evento criado',
    EVENT_UPDATED: 'Evento editado',
    EVENT_PUBLISHED: 'Evento publicado',
    EVENT_CANCELLED: 'Evento cancelado',
    EVENT_DELETED: 'Evento excluído',
    VERIFICATION_SUBMITTED: 'Verificação enviada',
    VERIFICATION_REVIEWED: 'Verificação analisada',
    RECEIVING_ACCOUNT_LINKED: 'Conta de recebimento vinculada',
    FINANCIAL_STATUS_CHANGED: 'Status financeiro alterado',
  };

  private readonly states: Record<string, string> = {
    OWNER: 'Proprietário', ADMIN: 'Administrador', FINANCEIRO: 'Financeiro', OPERADOR: 'Operador',
    PENDING: 'Pendente', IN_REVIEW: 'Em análise', APPROVED: 'Aprovado', REJECTED: 'Rejeitado',
    ACTIVE: 'Ativo', INACTIVE: 'Revogado',
  };

  protected stateLabel(value: string): string {
    return this.states[value] ?? value;
  }

  protected async load(page = 0): Promise<void> {
    if (this.loading()) return;
    this.loading.set(true);
    this.error.set('');
    try {
      this.page.set(await this.session.listOrganizationAudit(this.organizationId(), page));
    } catch (error) {
      if (error instanceof HttpErrorResponse && error.status === 403) {
        this.page.set(null);
        this.accessRejected.emit(error);
      }
      this.error.set('Não foi possível consultar o histórico.');
    } finally {
      this.loading.set(false);
    }
  }
}
