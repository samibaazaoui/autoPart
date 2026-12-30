import { HttpClient } from '@angular/common/http';
import { Injectable, inject, signal,isDevMode } from '@angular/core';
import { Observable, tap } from 'rxjs';
import { AuthResponse, LoginRequest, RegisterRequest, User } from './auth.models';

export const API_URL = isDevMode()
  ? 'http://localhost:8081/api'
  : 'https://autopart-83s2.onrender.com/api';
const TOKEN_KEY = 'autopart_token';

@Injectable({ providedIn: 'root' })
export class AuthService {
  private http = inject(HttpClient);
  readonly user = signal<User | null>(null);

  get token(): string | null {
    return localStorage.getItem(TOKEN_KEY);
  }

  login(data: LoginRequest): Observable<AuthResponse> {
    return this.http.post<AuthResponse>(`${API_URL}/users/login`, data)
      .pipe(tap(res => this.saveSession(res)));
  }

  register(data: RegisterRequest): Observable<AuthResponse> {
    return this.http.post<AuthResponse>(`${API_URL}/users/register`, data)
      .pipe(tap(res => this.saveSession(res)));
  }

  me(): Observable<User> {
    return this.http.get<User>(`${API_URL}/users/me`)
      .pipe(tap(user => this.user.set(user)));
  }

  logout(): void {
    localStorage.removeItem(TOKEN_KEY);
    this.user.set(null);
  }

  private saveSession(res: AuthResponse): void {
    localStorage.setItem(TOKEN_KEY, res.token);
    this.user.set(res.user);
  }
}