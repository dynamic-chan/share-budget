import { request } from './client'

export type BookType = 'PERSONAL' | 'SHARED'
export type MemberRole = 'ADMIN' | 'MEMBER'
export type InviteType = 'CODE' | 'USER'

export interface Book {
  id: number
  type: BookType
  name: string
  description: string | null
  color: string | null
  currency: string
  myRole: MemberRole
  memberCount: number
  createdAt: string
}

export interface Member {
  memberId: number
  userId: number
  nickname: string
  role: MemberRole
  joinedAt: string
  me: boolean
}

export interface Invitation {
  id: number
  type: InviteType
  code: string
  inviteeNickname: string | null
  inviteeEmail: string | null
  maxUses: number | null
  usedCount: number
  expiresAt: string
  createdAt: string
}

export interface InvitationPreview {
  code: string
  type: InviteType
  bookId: number
  bookName: string
  bookColor: string | null
  inviterNickname: string
  memberCount: number
  expiresAt: string
  alreadyMember: boolean
}

export interface ReceivedInvitation {
  id: number
  code: string
  bookId: number
  bookName: string
  inviterNickname: string
  expiresAt: string
}

export interface BookBody {
  name: string
  description?: string | null
  color?: string | null
}

export interface CreateInvitationBody {
  type: InviteType
  email?: string
  maxUses?: number | null
  expiresInDays?: number
}

export const booksApi = {
  list: () => request<Book[]>({ method: 'GET', url: '/books' }),
  get: (bookId: number) => request<Book>({ method: 'GET', url: `/books/${bookId}` }),
  create: (body: BookBody) => request<Book>({ method: 'POST', url: '/books', data: body }),
  update: (bookId: number, body: BookBody) => request<Book>({ method: 'PATCH', url: `/books/${bookId}`, data: body }),
  remove: (bookId: number) => request<null>({ method: 'DELETE', url: `/books/${bookId}` }),

  members: (bookId: number) => request<Member[]>({ method: 'GET', url: `/books/${bookId}/members` }),
  changeRole: (bookId: number, memberId: number, role: MemberRole) =>
    request<Member>({ method: 'PATCH', url: `/books/${bookId}/members/${memberId}/role`, data: { role } }),
  removeMember: (bookId: number, memberId: number) =>
    request<null>({ method: 'DELETE', url: `/books/${bookId}/members/${memberId}` }),
  leave: (bookId: number) => request<null>({ method: 'DELETE', url: `/books/${bookId}/members/me` }),

  invitations: (bookId: number) => request<Invitation[]>({ method: 'GET', url: `/books/${bookId}/invitations` }),
  createInvitation: (bookId: number, body: CreateInvitationBody) =>
    request<Invitation>({ method: 'POST', url: `/books/${bookId}/invitations`, data: body }),
  revokeInvitation: (bookId: number, invitationId: number) =>
    request<null>({ method: 'DELETE', url: `/books/${bookId}/invitations/${invitationId}` }),
}

export const invitationsApi = {
  preview: (code: string) => request<InvitationPreview>({ method: 'GET', url: `/invitations/${encodeURIComponent(code)}` }),
  accept: (code: string) => request<Book>({ method: 'POST', url: `/invitations/${encodeURIComponent(code)}/accept` }),
  decline: (code: string) => request<null>({ method: 'POST', url: `/invitations/${encodeURIComponent(code)}/decline` }),
  received: () => request<ReceivedInvitation[]>({ method: 'GET', url: '/users/me/invitations' }),
}

/** 초대 링크 — 프론트 라우트 /invite/:code */
export function inviteUrl(code: string) {
  return `${window.location.origin}/invite/${code}`
}
