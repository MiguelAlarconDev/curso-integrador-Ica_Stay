import { inject, Injectable } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { API_BASE_URL } from '../api.config';
import { SuperadminUserPage, SuperadminUserDetail } from '../models/superadmin-user';
@Injectable({ providedIn: 'root' })
export class SuperadminUserService {
  private readonly http = inject(HttpClient);
  private readonly url = `${inject(API_BASE_URL)}/api/v1/superadmin/users`;
  changeStatus(id: string, status: 'ACTIVE' | 'INACTIVE') {
    return this.http.patch<SuperadminUserDetail>(`${this.url}/${encodeURIComponent(id)}/status`, { status });
  }
  /** FIX-06: edits name and email; a blank password keeps the current one and is not sent. */
  updateProfile(id: string, profile: { name: string; email: string; password?: string }) {
    const body: { name: string; email: string; password?: string } = { name: profile.name, email: profile.email };
    if (profile.password) body.password = profile.password;
    return this.http.patch<SuperadminUserDetail>(`${this.url}/${encodeURIComponent(id)}`, body);
  }
  get(id: string) { return this.http.get<SuperadminUserDetail>(`${this.url}/${encodeURIComponent(id)}`); }
  list(query: { page: number; q: string; role: string; status: string }) {
    const params: Record<string, string | number> = { page: query.page };
    if (query.q) params['q'] = query.q;
    if (query.role) params['role'] = query.role;
    if (query.status) params['status'] = query.status;
    return this.http.get<SuperadminUserPage>(this.url, { params });
  }
}
