import type { OrganizationRole } from './organization-member';

export type OrganizationType = 'PF' | 'PJ';
export type VerificationStatus = 'PENDING' | 'IN_REVIEW' | 'APPROVED' | 'REJECTED';
export type VerificationReason = 'INVALID_DOCUMENT' | 'DATA_MISMATCH' | 'INSUFFICIENT_EVIDENCE';

export interface VerificationSummary {
  id: string;
  status: VerificationStatus;
  reason: VerificationReason | null;
  documentAvailable: boolean;
}

export type OnboardingPending = 'COMMERCIAL_NAME' | 'CONTACT_EMAIL' | 'FINANCIAL_APPROVAL';

export interface CreateOrganization {
  name: string;
  type: OrganizationType;
  document?: string;
}

export interface CommercialProfile {
  commercialName: string | null;
  contactEmail: string | null;
  description: string | null;
}

export interface OrganizationOnboarding extends CommercialProfile {
  id: string;
  name: string;
  type: OrganizationType;
  financialStatus: 'PENDING' | 'APPROVED';
  pending: OnboardingPending[];
  verificationStatus: VerificationStatus;
  verificationReason: VerificationReason | null;
  documentAvailable: boolean;
  publicSlug: string | null;
  logoUrl: string | null;
}

export interface OrganizationContext {
  id: string;
  name: string;
  type: OrganizationType;
  commercialName: string | null;
  role: OrganizationRole;
}

export interface ActiveOrganizationContext {
  organization: OrganizationContext;
  onboarding: OrganizationOnboarding | null;
}

export interface PublicOrganizationSettings {
  slug: string | null;
  logoUrl: string | null;
}

export interface PublicOrganizationEvent {
  slug: string;
  title: string;
  shortDescription: string;
  startDate: string;
}

export interface PublicOrganization {
  commercialName: string;
  description: string | null;
  logoUrl: string | null;
  slug: string;
  events: {
    content: PublicOrganizationEvent[];
    pageNumber: number;
    hasPrevious: boolean;
    hasNext: boolean;
  };
}
