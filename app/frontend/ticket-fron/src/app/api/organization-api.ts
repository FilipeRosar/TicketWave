import type { OrganizationAuditPage } from '../interfaces/organization-audit';
import type { OrganizationInvitation, OrganizationMember, OrganizationRole } from '../interfaces/organization-member';
import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import type { ActiveOrganizationContext, CommercialProfile, CreateOrganization, OrganizationContext, OrganizationOnboarding, PublicOrganization, PublicOrganizationSettings, VerificationSummary } from '../interfaces/organization';

const url = '/v1/api/organizations';

@Injectable({ providedIn: 'root' })
export class OrganizationApi {
  private readonly http = inject(HttpClient);

  list(accessToken: string): Promise<OrganizationContext[]> {
    return firstValueFrom(this.http.get<OrganizationContext[]>(url, this.options(accessToken)));
  }

  context(accessToken: string, id: string): Promise<ActiveOrganizationContext> {
    return firstValueFrom(this.http.get<ActiveOrganizationContext>(
      `${url}/${encodeURIComponent(id)}/context`, this.options(accessToken),
    ));
  }

  create(accessToken: string, request: CreateOrganization): Promise<{ id: string }> {
    return firstValueFrom(this.http.post<{ id: string }>(url, request, this.options(accessToken)));
  }

  save(accessToken: string, id: string, profile: CommercialProfile): Promise<OrganizationOnboarding> {
    return firstValueFrom(this.http.put<OrganizationOnboarding>(
      `${url}/${encodeURIComponent(id)}/commercial-profile`, profile, this.options(accessToken),
    ));
  }

  savePublicProfile(accessToken: string, id: string, settings: PublicOrganizationSettings) {
    return firstValueFrom(this.http.put<OrganizationOnboarding>(
      `${url}/${encodeURIComponent(id)}/public-profile`, settings, this.options(accessToken),
    ));
  }

  publicProfile(slug: string, page: number) {
    return this.http.get<PublicOrganization>(`/v1/api/public/organizations/${encodeURIComponent(slug)}`, {
      params: { page },
    });
  }

  submitVerification(accessToken: string, id: string, document?: string): Promise<VerificationSummary> {
    return firstValueFrom(this.http.post<VerificationSummary>(
      `${url}/${encodeURIComponent(id)}/verification/submit`, { document }, this.options(accessToken),
    ));
  }

  invite(token: string, id: string, email: string, role: OrganizationRole) {
    return firstValueFrom(this.http.post<OrganizationInvitation>(
      `${url}/${encodeURIComponent(id)}/invitations`, { email, role }, this.options(token)));
  }

  acceptInvitation(token: string, invitationToken: string) {
    return firstValueFrom(this.http.post<OrganizationMember>(
      url + '/invitations/accept', { token: invitationToken }, this.options(token)));
  }

  members(token: string, id: string) {
    return firstValueFrom(this.http.get<OrganizationMember[]>(`${url}/${encodeURIComponent(id)}/members`, this.options(token)));
  }

  changeRole(token: string, id: string, userId: string, role: OrganizationRole) {
    return firstValueFrom(this.http.put<OrganizationMember>(
      `${url}/${encodeURIComponent(id)}/members/${encodeURIComponent(userId)}`, { role }, this.options(token)));
  }

  revokeMember(token: string, id: string, userId: string) {
    return firstValueFrom(this.http.delete<void>(
      `${url}/${encodeURIComponent(id)}/members/${encodeURIComponent(userId)}`, this.options(token)));
  }

  audit(accessToken: string, id: string, page: number) {
    return firstValueFrom(this.http.get<OrganizationAuditPage>(`${url}/${encodeURIComponent(id)}/audit`, {
      ...this.options(accessToken), params: { page },
    }));
  }

  private options(accessToken: string) {
    return { headers: { Authorization: 'Bearer ' + accessToken } };
  }
}
