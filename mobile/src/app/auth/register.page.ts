import type { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { IonButton, IonInput, IonInputPasswordToggle, IonSpinner, NavController } from '@ionic/angular';

import { AuthService } from './auth';
import { AuthLayoutComponent } from './auth-layout.component';

@Component({
  selector: 'app-register',
  imports: [ReactiveFormsModule, AuthLayoutComponent, IonButton, IonInput, IonInputPasswordToggle, IonSpinner],
  template: `
    <app-auth-layout active="register">
      <h1>Créer un compte</h1>
      <br>
      <form class="auth-form" [formGroup]="form" (ngSubmit)="submit()">
        <ion-input formControlName="name" autocomplete="name" label="Nom complet"
                   labelPlacement="floating" fill="outline" errorText="Saisissez votre nom."></ion-input>
        <ion-input formControlName="email" type="email" inputmode="email" autocomplete="email"
                   label="Adresse e-mail" labelPlacement="floating" fill="outline"
                   errorText="Saisissez une adresse e-mail valide."></ion-input>
        <ion-input formControlName="password" type="password" autocomplete="new-password"
                   label="Mot de passe" labelPlacement="floating" fill="outline"
                   errorText="Entre 8 et 100 caractères.">
          <ion-input-password-toggle slot="end"></ion-input-password-toggle>
        </ion-input>
        <ion-input formControlName="confirm" type="password" autocomplete="new-password"
                   label="Confirmer le mot de passe" labelPlacement="floating" fill="outline"
                   errorText="Confirmez votre mot de passe.">
          <ion-input-password-toggle slot="end"></ion-input-password-toggle>
        </ion-input>
        @if (error()) { <div class="auth-error" role="alert">{{ error() }}</div> }
        <ion-button type="submit" expand="block" size="large" [disabled]="loading()">
          @if (loading()) { <ion-spinner name="crescent"></ion-spinner> } @else { Créer mon compte }
        </ion-button>
      </form>
    </app-auth-layout>
  `
})
export class RegisterPage {
  private auth = inject(AuthService);
  private nav = inject(NavController);
  loading = signal(false);
  error = signal('');
  form = inject(FormBuilder).nonNullable.group({
    name: ['', [Validators.required, Validators.pattern(/.*\S.*/), Validators.maxLength(150)]],
    email: ['', [Validators.required, Validators.email]],
    password: ['', [Validators.required, Validators.minLength(8), Validators.maxLength(100)]],
    confirm: ['', Validators.required]
  });

  submit(): void {
    if (this.form.invalid) { this.form.markAllAsTouched(); return; }
    if (this.loading()) return;
    const { confirm, ...data } = this.form.getRawValue();
    if (confirm !== data.password) {
      this.error.set('Les mots de passe ne correspondent pas.');
      return;
    }
    this.loading.set(true);
    this.error.set('');
    this.auth.register(data).subscribe({
      next: () => {
        this.loading.set(false);
        this.form.reset();
        this.nav.navigateRoot('/tabs/tab1');
      },
      error: (e: HttpErrorResponse) => {
        this.loading.set(false);
        this.error.set(e.status === 0 ? 'Serveur injoignable.'
          : e.status === 409 ? 'Cet e-mail est déjà utilisé.'
          : 'L’inscription a échoué.');
      }
    });
  }
}