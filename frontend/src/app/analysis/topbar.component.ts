import { Component, inject } from '@angular/core';
import { Router } from '@angular/router';
import { AuthService } from '../auth/auth.service';
import { LogoComponent } from '../auth/logo.component';

@Component({
  selector: 'app-topbar',
  standalone: true,
  imports: [LogoComponent],
  template: `<header><app-logo /><button type="button" (click)="logout()">Se déconnecter</button></header>`,
  styles: [`
    header { display: flex; justify-content: space-between; align-items: center; padding: 16px 5%;
      border-bottom: 1px solid #eef1f6; }
    button {
    padding: 10px 20px;
    border: 1px solid #1e40af;
    border-radius: 9px;

    background: linear-gradient(135deg, #1e3a8a, #1d4ed8);
    color: #ffffff;

    font: inherit;
    font-weight: 600;
    font-size: 14px;
    letter-spacing: 0.2px;

    cursor: pointer;

    box-shadow: 0 3px 8px rgba(30, 64, 175, 0.22);

    transition:
        background 0.25s ease,
        transform 0.2s ease,
        box-shadow 0.25s ease;
}

/* Survol */
button:hover {
    background: linear-gradient(135deg, #172554, #1e40af);
    box-shadow: 0 6px 14px rgba(30, 64, 175, 0.30);
    transform: translateY(-2px);
}

/* Clic */
button:active {
    transform: translateY(0) scale(0.97);
    box-shadow: 0 2px 5px rgba(30, 64, 175, 0.20);
}

/* Focus clavier */
button:focus-visible {
    outline: 3px solid rgba(59, 130, 246, 0.35);
    outline-offset: 3px;
}

/* Désactivé */
button:disabled {
    background: #94a3b8;
    border-color: #94a3b8;
    color: #e2e8f0;
    cursor: not-allowed;
    box-shadow: none;
    transform: none;
}
  `]
})
export class TopbarComponent {
  private auth = inject(AuthService);
  private router = inject(Router);

  logout(): void {
    this.auth.logout();
    this.router.navigate(['/login']);
  }
}