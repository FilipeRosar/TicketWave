export type OrganizationRole = 'OWNER' | 'ADMIN' | 'FINANCEIRO' | 'OPERADOR';
export interface OrganizationMember { userId: string; name: string; role: OrganizationRole; status: 'ACTIVE' | 'INACTIVE' }
export interface OrganizationInvitation { url: string; expiresAt: string }
