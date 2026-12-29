
import type { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { IonButton, IonInput, IonInputPasswordToggle, IonSpinner, NavController } from '@ionic/angular';

import { AuthService } from './auth';
import { AuthLayoutComponent } from './auth-layout.component';

@Component({
  selector: 'app-login',
  imports: [ReactiveFormsModule, IonButton, AuthLayoutComponent, IonInput, IonInputPasswordToggle, IonSpinner],
  template: `
    <app-auth-layout active="login">
      <h1>Connexion</h1>
      <br>
      <form class="auth-form" [formGroup]="form" (ngSubmit)="submit()">
        <ion-input formControlName="email" type="email" inputmode="email" autocomplete="email"
                   label="Adresse e-mail" labelPlacement="floating" fill="outline"
                   errorText="Saisissez une adresse e-mail valide."></ion-input>
        <ion-input formControlName="password" type="password" autocomplete="current-password"
                   label="Mot de passe" labelPlacement="floating" fill="outline"
                   errorText="Saisissez votre mot de passe.">
          <ion-input-password-toggle slot="end"></ion-input-password-toggle>
        </ion-input>
        @if (error()) { <div class="auth-error" role="alert">{{ error() }}</div> }
        <ion-button type="submit" expand="block" size="large" [disabled]="loading()">
          @if (loading()) { <ion-spinner name="crescent"></ion-spinner> } @else { Se connecter }
        </ion-button>
      </form>
    </app-auth-layout>
  `
})
export class LoginPage {
  private auth = inject(AuthService);
  private nav = inject(NavController);
  loading = signal(false);
  error = signal('');
  form = inject(FormBuilder).nonNullable.group({
    email: ['', [Validators.required, Validators.email]],
    password: ['', Validators.required]
  });

  submit(): void {
    if (this.form.invalid) { this.form.markAllAsTouched(); return; }
    if (this.loading()) return;    this.loading.set(true);
    this.error.set('');
    this.auth.login(this.form.getRawValue()).subscribe({
      next: () => {
        this.loading.set(false);
        this.form.reset();
        this.nav.navigateRoot('/tabs/tab1');
      },
      error: (e: HttpErrorResponse) => {
        this.loading.set(false);
        this.error.set(e.status === 0 ? 'Serveur injoignable.'
          : e.status === 401 || e.status === 403 ? 'E-mail ou mot de passe incorrect.'
          : 'La connexion a échoué.');
      }
    });
  }
}