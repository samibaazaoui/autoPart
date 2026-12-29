import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { AbstractControl, FormBuilder, ReactiveFormsModule, ValidationErrors, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { AuthLayoutComponent } from './auth-layout.component';
import { AuthService } from './auth.service';

function samePasswords(group: AbstractControl): ValidationErrors | null {
  return group.get('password')?.value === group.get('confirm')?.value ? null : { mismatch: true };
}

@Component({
  selector: 'app-register',
  standalone: true,
  imports: [ReactiveFormsModule, RouterLink, AuthLayoutComponent],
  templateUrl: './register.component.html'
})
export class RegisterComponent {
  private auth = inject(AuthService);
  private router = inject(Router);

  loading = signal(false);
  error = signal('');
  showPassword = signal(false);

  // Mêmes règles que RegisterRequest côté Spring Boot
  form = inject(FormBuilder).nonNullable.group({
    name: ['', [Validators.required, Validators.pattern(/.*\S.*/), Validators.maxLength(150)]],
    email: ['', [Validators.required, Validators.email]],
    password: ['', [Validators.required, Validators.minLength(8), Validators.maxLength(100)]],
    confirm: ['', Validators.required]
  }, { validators: samePasswords });

  invalid(name: 'name' | 'email' | 'password' | 'confirm'): boolean {
    const c = this.form.controls[name];
    const mismatch = name === 'confirm' && this.form.hasError('mismatch');
    return c.touched && (c.invalid || mismatch);
  }

  submit(): void {
    if (this.form.invalid) { this.form.markAllAsTouched(); return; }
    this.loading.set(true);
    this.error.set('');

    const { confirm, ...data } = this.form.getRawValue();
    this.auth.register(data).subscribe({
      next: () => {
        // enregistre pour remplir la page de connexion plus tard
        (window as any).creds?.set({ email: data.email, password: data.password });
        this.router.navigate(['/home']);
      },
      error: (e: HttpErrorResponse) => {
        this.loading.set(false);
        this.error.set(
          e.status === 0 ? 'Serveur injoignable. Vérifiez que le backend tourne sur le port 8081.'
          : e.status === 409 ? 'Cet e-mail est déjà utilisé. Connectez-vous ou choisissez-en un autre.'
          : 'L’inscription a échoué. Vérifiez les champs et réessayez.'
        );
      }
    });
  }
}