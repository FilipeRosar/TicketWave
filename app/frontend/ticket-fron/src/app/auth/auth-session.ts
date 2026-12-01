import type { OrganizationRole } from '../interfaces/organization-member';
import { HttpErrorResponse } from '@angular/common/http';
import { DestroyRef, inject, Injectable, signal } from '@angular/core';
import { StripeApi } from '../api/stripe-api';
import type { CheckoutRequest } from '../interfaces/checkout';
import { AuthApi } from '../api/auth-api';
import { OrganizationApi } from '../api/organization-api';
import type { CommercialProfile, CreateOrganization, PublicOrganizationSettings } from '../interfaces/organization';
import { EventsApi } from '../api/events-api';
import { ParticipantProfileApi } from '../api/participant-profile-api';
import type { Profile, Registration, Tokens } from '../interfaces/auth';

@Injectable({ providedIn: 'root' })
export class AuthSession {
  private readonly api = inject(AuthApi);
  private readonly stripe = inject(StripeApi);
  private readonly events = inject(EventsApi);
  private readonly organizations = inject(OrganizationApi);
  private readonly profiles = inject(ParticipantProfileApi);
  private readonly profile = signal<Profile | null>(null);
  private readonly notice = signal('');
  private tokens?: Tokens;
  private timer?: ReturnType<typeof setTimeout>;
  private renewal?: Promise<void>;

  readonly user = this.profile.asReadonly();
  readonly sessionNotice = this.notice.asReadonly();

  constructor() {
    inject(DestroyRef).onDestroy(() => clearTimeout(this.timer));
  }

  register(details: Registration): Promise<void> {
    return this.api.register(details);
  }

  async login(email: string, password: string): Promise<void> {
    await this.startSession(await this.api.login(email, password));
  }

  async loginWithGoogle(credential: string, password?: string): Promise<void> {
    await this.startSession(await this.api.loginWithGoogle(credential, password));
  }

  private async startSession(tokens: Tokens): Promise<void> {
    const profile = await this.api.getProfile(tokens.accessToken);
    this.profile.set(profile);
    this.notice.set('');
    this.setTokens(tokens);
  }

  checkoutBatches(id: string) {
    return this.stripe.batches(this.accessToken(), id);
  }

  startCheckout(request: CheckoutRequest) {
    return this.stripe.checkout(this.accessToken(), request);
  }

  getCheckoutOrder(id: string) {
    return this.stripe.order(this.accessToken(), id);
  }

  startReceivingOnboarding(id: string) {
    return this.stripe.onboarding(this.accessToken(), id);
  }

  inviteToOrganization(id: string, email: string, role: OrganizationRole) {
    return this.organizations.invite(this.accessToken(), id, email, role);
  }

  acceptOrganizationInvitation(token: string) {
    return this.organizations.acceptInvitation(this.accessToken(), token);
  }

  listOrganizationMembers(id: string) {
    return this.organizations.members(this.accessToken(), id);
  }

  changeOrganizationRole(id: string, userId: string, role: OrganizationRole) {
    return this.organizations.changeRole(this.accessToken(), id, userId, role);
  }

  revokeOrganizationMember(id: string, userId: string) {
    return this.organizations.revokeMember(this.accessToken(), id, userId);
  }

  listOrganizations() {
    return this.organizations.list(this.accessToken());
  }

  listOrganizationAudit(id: string, page: number) {
    return this.organizations.audit(this.accessToken(), id, page);
  }

  getOrganizationContext(id: string) {
    return this.organizations.context(this.accessToken(), id);
  }

  createOrganization(request: CreateOrganization) {
    return this.organizations.create(this.accessToken(), request);
  }

  submitOrganizationVerification(id: string, document?: string) {
    return this.organizations.submitVerification(this.accessToken(), id, document);
  }

  saveCommercialProfile(id: string, profile: CommercialProfile) {
    return this.organizations.save(this.accessToken(), id, profile);
  }

  savePublicOrganizationProfile(id: string, settings: PublicOrganizationSettings) {
    return this.organizations.savePublicProfile(this.accessToken(), id, settings);
  }

  listPublishedEvents(page: number) {
    return this.events.list(this.accessToken(), page);
  }

  getEventDetails(id: string) {
    return this.events.details(this.accessToken(), id);
  }

  getParticipantProfile() {
    return this.profiles.get(this.accessToken());
  }

  getConnectionSuggestions() {
    return this.profiles.suggestions(this.accessToken());
  }

  saveParticipantProfile(data: FormData) {
    return this.profiles.save(this.accessToken(), data);
  }

  deleteParticipantProfile() {
    return this.profiles.delete(this.accessToken());
  }

  private accessToken(): string {
    if (!this.tokens) throw new Error('Entre para acessar seu perfil.');
    return this.tokens.accessToken;
  }

  async logout(): Promise<void> {
    clearTimeout(this.timer);
    await this.renewal;
    clearTimeout(this.timer);
    if (!this.tokens) return;

    try {
      await this.api.logout(this.tokens.refreshToken);
    } catch (error) {
      if (!(error instanceof HttpErrorResponse) || error.status !== 401) {
        this.setTokens(this.tokens);
        throw error;
      }
    }
    this.clear();
  }

  private setTokens(tokens: Tokens): void {
    this.tokens = tokens;
    clearTimeout(this.timer);
    const delay = Math.max(1_000, tokens.expiresIn - Math.min(30_000, tokens.expiresIn / 10));
    this.timer = setTimeout(() => {
      this.renewal = this.renew(tokens).finally(() => { this.renewal = undefined; });
    }, delay);
  }

  private async renew(tokens: Tokens): Promise<void> {
    try {
      const refreshed = await this.api.refresh(tokens.refreshToken);
      this.setTokens(refreshed);
    } catch {
      this.clear();
      this.notice.set('Não foi possível renovar a sessão. Entre novamente.');
    }
  }

  private clear(): void {
    clearTimeout(this.timer);
    this.tokens = undefined;
    this.profile.set(null);
  }
}
