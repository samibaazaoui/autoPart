import { HttpErrorResponse } from '@angular/common/http';
import { Component, OnInit, inject } from '@angular/core';
import { Router } from '@angular/router';
import { AuthService } from './auth.service';

@Component({
  selector: 'app-home',
  standalone: true,
  template: `
    <main style="max-width:640px;margin:80px auto;padding:0 24px">
      <h1>Bienvenue {{ auth.user()?.name }}</h1>
      <p class="sub">{{ auth.user()?.email }}</p>
      <button class="primary" type="button" (click)="logout()">Se déconnecter</button>
    </main>
  `
})
export class HomeComponent implements OnInit {
  auth = inject(AuthService);
  private router = inject(Router);

  ngOnInit(): void {
    this.auth.me().subscribe({
      error: (e: HttpErrorResponse) => {
        if (e.status === 401 || e.status === 403) this.logout(); // token expiré
      }
    });
  }

  logout(): void {
    this.auth.logout();
    this.router.navigate(['/login']);
  }
}