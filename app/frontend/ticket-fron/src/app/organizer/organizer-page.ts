import { OrganizationAudit } from './organization-audit';
import { OrganizationTeam } from './organization-team';
import { redirectToStripe } from '../api/stripe-redirect';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, OnInit, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AuthSession } from '../auth/auth-session';
import type { ActiveOrganizationContext, OnboardingPending, OrganizationContext, OrganizationType, VerificationReason, VerificationStatus } from '../interfaces/organization';
import { ThemeToggle } from '../theme/theme-toggle';

@Component({
  selector: 'app-organizer-page',
  imports: [RouterLink, ThemeToggle, OrganizationTeam, OrganizationAudit],
  templateUrl: './organizer-page.html',
  styleUrl: './organizer-page.css',
})
export class OrganizerPage implements OnInit {
  protected readonly session = inject(AuthSession);
  protected readonly organizations = signal<OrganizationContext[]>([]);
  protected readonly active = signal<ActiveOrganizationContext | null>(null);
  protected readonly roleLabels = {
    OWNER: 'Proprietário',
    ADMIN: 'Administrador',
    FINANCEIRO: 'Financeiro',
    OPERADOR: 'Operador',
  };
  protected readonly type = signal<OrganizationType>('PF');
  protected readonly creating = signal(false);
  protected readonly loaded = signal(false);
  protected readonly busy = signal(false);
  protected readonly message = signal('');
  protected readonly error = signal('');
  protected readonly pendingLabels: Record<OnboardingPending, string> = {
    COMMERCIAL_NAME: 'Preencher o nome comercial',
    CONTACT_EMAIL: 'Informar o e-mail de contato',
    FINANCIAL_APPROVAL: 'Aguardar a habilitação financeira',
  };

  protected readonly verificationLabels: Record<VerificationStatus, string> = {
    PENDING: 'Pendente',
    IN_REVIEW: 'Em análise',
    APPROVED: 'Aprovada',
    REJECTED: 'Rejeitada',
  };
  protected readonly verificationReasons: Record<VerificationReason, string> = {
    INVALID_DOCUMENT: 'O documento informado precisa ser corrigido.',
    DATA_MISMATCH: 'Os dados cadastrais precisam ser revisados.',
    INSUFFICIENT_EVIDENCE: 'Os dados disponíveis foram insuficientes para a análise.',
  };

  ngOnInit(): void {
    if (this.session.user()) void this.load();
  }

  protected async load(selectedId = this.active()?.organization.id): Promise<void> {
    this.error.set('');
    this.loaded.set(false);
    try {
      const organizations = await this.session.listOrganizations();
      this.organizations.set(organizations);
      const id = organizations.find(organization => organization.id === selectedId)?.id ?? organizations[0]?.id;
      this.active.set(id ? await this.session.getOrganizationContext(id) : null);
      this.creating.set(!organizations.length);
      this.loaded.set(true);
    } catch (error) {
      this.showError(error);
    }
  }

  protected async select(id: string): Promise<void> {
    if (this.busy()) return;
    this.busy.set(true);
    this.creating.set(false);
    this.error.set('');
    this.message.set('');
    try {
      const context = await this.session.getOrganizationContext(id);
      this.active.set(context);
      this.organizations.update(items => items.map(item => item.id === id ? context.organization : item));
    } catch (error) {
      await this.handleContextError(error);
    } finally {
      this.busy.set(false);
    }
  }

  protected startCreating(): void {
    this.type.set('PF');
    this.creating.set(true);
    this.error.set('');
    this.message.set('');
  }

  protected async register(event: SubmitEvent, form: HTMLFormElement): Promise<void> {
    event.preventDefault();
    if (this.busy()) return;
    const data = new FormData(form);
    const document = String(data.get('document') ?? '').trim();
    this.busy.set(true);
    this.error.set('');
    this.message.set('');
    try {
      const organization = await this.session.createOrganization({
        name: String(data.get('name') ?? '').trim(), type: this.type(), document: document || undefined,
      });
      await this.load(organization.id);
      if (this.loaded()) this.message.set('Organização cadastrada.');
    } catch (error) {
      this.showError(error);
    } finally {
      this.busy.set(false);
    }
  }

  protected async save(event: SubmitEvent, form: HTMLFormElement, id: string): Promise<void> {
    event.preventDefault();
    if (this.busy()) return;
    const data = new FormData(form);
    this.busy.set(true);
    this.error.set('');
    this.message.set('');
    try {
      const updated = await this.session.saveCommercialProfile(id, {
        commercialName: this.field(data, 'commercialName'),
        contactEmail: this.field(data, 'contactEmail'),
        description: this.field(data, 'description'),
      });
      this.active.update(context => context?.organization.id === id ? {
        organization: { ...context.organization, commercialName: updated.commercialName },
        onboarding: updated,
      } : context);
      this.organizations.update(items => items.map(item => item.id === id
        ? { ...item, commercialName: updated.commercialName } : item));
      this.message.set('Perfil comercial salvo.');
    } catch (error) {
      await this.handleContextError(error);
    } finally {
      this.busy.set(false);
    }
  }

  protected async savePublicProfile(event: SubmitEvent, form: HTMLFormElement, id: string): Promise<void> {
    event.preventDefault();
    if (this.busy()) return;
    const data = new FormData(form);
    this.busy.set(true);
    this.error.set('');
    this.message.set('');
    try {
      const updated = await this.session.savePublicOrganizationProfile(id, {
        slug: this.field(data, 'slug'),
        logoUrl: this.field(data, 'logoUrl'),
      });
      this.active.update(context => context?.organization.id === id ? { ...context, onboarding: updated } : context);
      this.message.set(updated.publicSlug ? 'Página pública salva.' : 'Página pública desativada.');
    } catch (error) {
      if (error instanceof HttpErrorResponse && error.status === 409) {
        this.error.set('Esse endereço já está em uso ou a organização foi alterada. Confira os dados e tente novamente.');
      } else {
        await this.handleContextError(error);
      }
    } finally {
      this.busy.set(false);
    }
  }

  protected async submitVerification(event: SubmitEvent, form: HTMLFormElement, id: string): Promise<void> {
    event.preventDefault();
    if (this.busy()) return;
    this.busy.set(true);
    this.error.set('');
    this.message.set('');
    try {
      const result = await this.session.submitOrganizationVerification(id, this.field(new FormData(form), 'document') ?? undefined);
      this.active.update(context => context?.organization.id === id && context.onboarding ? {
        ...context,
        onboarding: {
          ...context.onboarding,
          verificationStatus: result.status,
          verificationReason: result.reason,
          documentAvailable: result.documentAvailable,
        },
      } : context);
      this.message.set('Verificação enviada para análise.');
    } catch (error) {
      await this.handleContextError(error);
    } finally {
      this.busy.set(false);
    }
  }

  protected async configureReceiving(id: string): Promise<void> {
    if (this.busy()) return;
    this.busy.set(true);
    this.error.set('');
    try {
      const onboarding = await this.session.startReceivingOnboarding(id);
      redirectToStripe(onboarding.url, 'connect.stripe.com');
    } catch (error) {
      await this.handleContextError(error);
    } finally {
      this.busy.set(false);
    }
  }

  protected async revalidateContext(error: HttpErrorResponse): Promise<void> {
    if (!this.busy()) await this.handleContextError(error);
  }

  private async handleContextError(error: unknown): Promise<void> {
    if (error instanceof HttpErrorResponse && error.status === 403) {
      const previousId = this.active()?.organization.id;
      this.active.set(null);
      await this.load(previousId);
    }
    this.showError(error);
  }

  private field(data: FormData, name: string): string | null {
    return String(data.get(name) ?? '').trim() || null;
  }

  private showError(error: unknown): void {
    const response = error instanceof HttpErrorResponse ? error.error : undefined;
    this.error.set(response?.violations?.[0]?.message ?? response?.message ?? 'Não foi possível concluir. Tente novamente.');
  }
}
