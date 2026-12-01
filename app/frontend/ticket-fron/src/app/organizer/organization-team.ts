import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, input, output, signal } from '@angular/core';
import { AuthSession } from '../auth/auth-session';
import type { OrganizationMember, OrganizationRole } from '../interfaces/organization-member';

@Component({
  selector: 'app-organization-team',
  template: `
    <section class="team">
      <h2>Colaboradores</h2>
      @if (canManage()) {
        <form (submit)="invite($event, email.value, role.value)">
          <label for="invite-email">E-mail do colaborador</label>
          <input #email id="invite-email" type="email" required maxlength="255">
          <label for="invite-role">Papel</label>
          <select #role id="invite-role">
            @for (option of roles; track option) { <option>{{ option }}</option> }
          </select>
          <button [disabled]="busy()">Gerar convite</button>
        </form>
        @if (link()) {
          <label for="invite-link">Link pessoal válido por 48 horas</label>
          <input id="invite-link" readonly [value]="link()" (focus)="selectLink($event)">
        }
      }
      <button type="button" [disabled]="busy()" (click)="load()">Carregar vínculos</button>
      @for (member of members(); track member.userId) {
        <div class="member">
          <span>{{ member.name }} · {{ member.role }} · {{ member.status === 'ACTIVE' ? 'Ativo' : 'Revogado' }}</span>
          @if (canManage() && member.status === 'ACTIVE') {
            <select #change [attr.aria-label]="'Papel de ' + member.name">
              @for (option of roles; track option) { <option [selected]="member.role === option">{{ option }}</option> }
            </select>
            <button type="button" [disabled]="busy()" (click)="saveRole(member.userId, change.value)">Salvar papel</button>
            @if (confirmId() === member.userId) {
              <button type="button" [disabled]="busy()" (click)="revoke(member.userId)">Confirmar revogação</button>
              <button type="button" (click)="confirmId.set(null)">Cancelar</button>
            } @else {
              <button type="button" [disabled]="busy()" (click)="confirmId.set(member.userId)">Revogar</button>
            }
          }
        </div>
      }
      @if (error()) { <p role="alert">{{ error() }}</p> }
    </section>
  `,
  styles: `
    .team { display: grid; gap: 10px; padding: 22px; border-radius: 16px;
      border: 1px solid var(--wave-line); background: var(--wave-surface); }
    h2, label, button { font-weight: 750; }
    form { display: grid; gap: 7px; }
    input, select, button { min-width: 0; padding: 8px 10px; border: 1px solid var(--wave-line); border-radius: 8px; }
    button { justify-self: start; cursor: pointer; background: var(--wave-mist); }
    .member { display: flex; flex-wrap: wrap; gap: 8px; padding-block: 9px; border-top: 1px solid var(--wave-line); }
    .member span { flex-basis: 100%; overflow-wrap: anywhere; }
  `,
})
export class OrganizationTeam {
  private readonly session = inject(AuthSession);
  readonly organizationId = input.required<string>();
  readonly canManage = input.required<boolean>();
  readonly accessRejected = output<HttpErrorResponse>();
  protected readonly roles: OrganizationRole[] = ['OPERADOR', 'FINANCEIRO', 'ADMIN', 'OWNER'];
  protected readonly members = signal<OrganizationMember[]>([]);
  protected readonly link = signal('');
  protected readonly error = signal('');
  protected readonly busy = signal(false);
  protected readonly confirmId = signal<string | null>(null);

  protected selectLink(event: FocusEvent): void {
    (event.target as HTMLInputElement).select();
  }

  protected invite(event: SubmitEvent, email: string, role: string): Promise<void> {
    event.preventDefault();
    this.link.set('');
    return this.run(async () => {
      const invite = await this.session.inviteToOrganization(this.organizationId(), email.trim(), role as OrganizationRole);
      this.link.set(invite.url);
    });
  }

  protected load(): Promise<void> {
    return this.run(async () => this.members.set(await this.session.listOrganizationMembers(this.organizationId())));
  }

  protected saveRole(userId: string, role: string): Promise<void> {
    return this.run(async () => {
      const updated = await this.session.changeOrganizationRole(this.organizationId(), userId, role as OrganizationRole);
      this.members.update(members => members.map(member => member.userId === userId ? updated : member));
    });
  }

  protected revoke(userId: string): Promise<void> {
    return this.run(async () => {
      await this.session.revokeOrganizationMember(this.organizationId(), userId);
      this.members.update(members => members.map(member => member.userId === userId ? { ...member, status: 'INACTIVE' } : member));
      this.confirmId.set(null);
    });
  }

  private async run(action: () => Promise<void>): Promise<void> {
    if (this.busy()) return;
    this.busy.set(true);
    this.error.set('');
    try {
      await action();
    } catch (error) {
      if (error instanceof HttpErrorResponse && error.status === 403) this.accessRejected.emit(error);
      const message = error instanceof HttpErrorResponse ? error.error?.message : undefined;
      this.error.set(typeof message === 'string' ? message : 'Não foi possível concluir.');
    } finally {
      this.busy.set(false);
    }
  }
}
