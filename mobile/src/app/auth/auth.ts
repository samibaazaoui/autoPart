import { HttpClient, type HttpInterceptorFn } from '@angular/common/http';
import { Injectable, inject,isDevMode } from '@angular/core';
import { Router, type CanActivateFn } from '@angular/router';
import { tap, type Observable } from 'rxjs';

export const API_URL = isDevMode()
  ? `http://${location.hostname}:8081/api`
  : 'https://autopart-83s2.onrender.com/api';const TOKEN_KEY = 'autopart_token';

@Injectable({ providedIn: 'root' })
export class AuthService {
  private http = inject(HttpClient);

  get token(): string | null { return localStorage.getItem(TOKEN_KEY); }

  login(data: { email: string; password: string }): Observable<{ token: string }> {    return this.http.post<{ token: string }>(`${API_URL}/users/login`, data)
      .pipe(tap(res => localStorage.setItem(TOKEN_KEY, res.token)));
  }
register(data: { name: string; email: string; password: string }): Observable<{ token: string }> {    return this.http.post<{ token: string }>(`${API_URL}/users/register`, data)
    .pipe(tap(res => localStorage.setItem(TOKEN_KEY, res.token)));
  }

  logout(): void { localStorage.removeItem(TOKEN_KEY); }
}

export const authInterceptor: HttpInterceptorFn = (req, next) => {
  const token = inject(AuthService).token;
  if (!token || !req.url.startsWith(API_URL) || /\/users\/(login|register)$/.test(req.url)) {
    return next(req);
  }
  return next(req.clone({ setHeaders: { Authorization: `Bearer ${token}` } }));
};

export const authGuard: CanActivateFn = () =>
  inject(AuthService).token ? true : inject(Router).createUrlTree(['/login']);
export const guestGuard: CanActivateFn = () =>
  inject(AuthService).token ? inject(Router).createUrlTree(['/tabs/tab1']) : true;