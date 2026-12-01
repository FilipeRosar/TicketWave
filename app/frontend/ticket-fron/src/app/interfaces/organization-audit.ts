export type OrganizationAuditAction =
  | 'MEMBER_INVITED' | 'MEMBER_JOINED' | 'MEMBER_ROLE_CHANGED' | 'MEMBER_REVOKED'
  | 'EVENT_CREATED' | 'EVENT_UPDATED' | 'EVENT_PUBLISHED' | 'EVENT_CANCELLED' | 'EVENT_DELETED'
  | 'VERIFICATION_SUBMITTED' | 'VERIFICATION_REVIEWED'
  | 'RECEIVING_ACCOUNT_LINKED' | 'FINANCIAL_STATUS_CHANGED';

export interface OrganizationAuditEntry {
  id: string;
  organizationId: string;
  actorId: string | null;
  actorType: 'USER' | 'STRIPE';
  action: OrganizationAuditAction;
  resourceId: string;
  occurredAt: string;
  result: 'SUCCESS';
  previousValue: string | null;
  newValue: string | null;
}

export interface OrganizationAuditPage {
  content: OrganizationAuditEntry[];
  pageNumber: number;
  hasPrevious: boolean;
  hasNext: boolean;
}
