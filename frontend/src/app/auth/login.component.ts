import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { AuthLayoutComponent } from './auth-layout.component';
import { AuthService } from './auth.service';

@Component({
  selector: 'app-login',
  standalone: true,
  imports: [ReactiveFormsModule, RouterLink, AuthLayoutComponent],
  templateUrl: './login.component.html'
})
export class LoginComponent {
  private auth = inject(AuthService);
  private router = inject(Router);
  // existe seulement dans Electron (preload.js)
  private creds = (window as any).creds;

  loading = signal(false);
  error = signal('');
  showPassword = signal(false);
  remember = signal(false);

  form = inject(FormBuilder).nonNullable.group({
    email: ['', [Validators.required, Validators.email]],
    password: ['', Validators.required]
  });

  constructor() {
    // remplit les champs avec les identifiants enregistrés
    this.creds?.get().then((saved: { email: string; password: string } | null) => {
      if (saved && this.form.pristine) {
        this.form.setValue({ email: saved.email, password: saved.password });
        this.remember.set(true);
      }
    });
  }

  invalid(name: 'email' | 'password'): boolean {
    const c = this.form.controls[name];
    return c.invalid && c.touched;
  }

  submit(): void {
    if (this.form.invalid) { this.form.markAllAsTouched(); return; }
    this.loading.set(true);
    this.error.set('');

    const data = this.form.getRawValue();
    this.auth.login(data).subscribe({
      next: () => {
        this.creds?.set(this.remember() ? data : null);
        this.router.navigate(['/home']);
      },
      error: (e: HttpErrorResponse) => {
        this.loading.set(false);
        this.error.set(
          e.status === 0 ? 'Serveur injoignable. Vérifiez que le backend tourne sur le port 8081.'
          : e.status === 401 || e.status === 403 ? 'E-mail ou mot de passe incorrect.'
          : 'La connexion a échoué. Réessayez.'
        );
      }
    });
  }
}