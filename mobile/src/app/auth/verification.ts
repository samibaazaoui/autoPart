import { HttpClient } from '@angular/common/http';
import { Component, Injectable, inject, input } from '@angular/core';
import { IonIcon, ToastController } from '@ionic/angular';
import { addIcons } from 'ionicons';
import { shieldCheckmark, timeOutline } from 'ionicons/icons';
import { firstValueFrom } from 'rxjs';

import { API_URL } from './auth';

@Injectable({ providedIn: 'root' })
export class VerificationService {
  private http = inject(HttpClient);
  private toasts = inject(ToastController);

  async canAnalyze(): Promise<boolean> {
    try {
      const user = await firstValueFrom(this.http.get<{ verified: boolean }>(`${API_URL}/users/me`));
      if (user.verified) return true;
    } catch {
      // Statut inconnu : on laisse passer, le serveur vérifie aussi (423).
      return true;
    }
    await this.warn();
    return false;
  }

  async warn(): Promise<void> {
    const toast = await this.toasts.create({
      header: 'Compte non vérifié',
      message: 'L’analyse sera disponible après validation par l’administrateur.',
      duration: 4000,
      position: 'top',
      cssClass: 'toast-unverified',
      buttons: [{ text: 'OK', role: 'cancel' }]
    });
    await toast.present();
  }
}

@Component({
  selector: 'app-verified-badge',
  imports: [IonIcon],
  template: `
    <div class="badge" [class.ok]="verified()" role="status">
      <ion-icon [name]="verified() ? 'shield-checkmark' : 'time-outline'" aria-hidden="true"></ion-icon>
      <div>
        <strong>{{ verified() ? 'Compte vérifié' : 'En attente de vérification' }}</strong>
        <p>{{ verified() ? 'Vous pouvez analyser vos pièces.' : 'L’administrateur doit valider votre compte.' }}</p>
      </div>
    </div>
  `,
  styles: [`
    .badge { display: flex; align-items: center; gap: 12px; margin: 12px 16px; padding: 14px 16px;
      border-radius: 16px; border: 1px solid #ffd8bd; background: var(--ap-warn-bg); color: var(--ap-warn); }
    .badge.ok { border-color: #bfe6cd; background: var(--ap-ok-bg); color: var(--ap-ok); }
    ion-icon { flex: none; font-size: 28px; }
    strong { font-size: .95rem; }
    p { margin: 2px 0 0; font-size: .82rem; }
  `]
})
export class VerifiedBadgeComponent {
  readonly verified = input.required<boolean>();

  constructor() { addIcons({ shieldCheckmark, timeOutline }); }
}