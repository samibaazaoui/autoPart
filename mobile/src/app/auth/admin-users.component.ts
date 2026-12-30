import { HttpClient } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { IonSpinner, IonToggle, ToastController } from '@ionic/angular';

import { API_URL } from './auth';

interface AdminUser {
  id: string;
  name: string;
  email: string;
  role: string;
  verified: boolean;
}

@Component({
  selector: 'app-admin-users',
  imports: [IonSpinner, IonToggle],
  template: `
    <section>
      <div class="head">
        <h3>Utilisateurs</h3>
        @if (users()) { <span class="count">{{ pending() }} en attente</span> }
      </div>

      @if (error()) {
        <p class="msg error" role="alert">{{ error() }}</p>
        <button type="button" class="retry" (click)="load()">Réessayer</button>
      }

      @if (users(); as list) {
        @for (u of list; track u.id) {
          <div class="row">
            <div class="who">
              <strong>{{ u.name }}</strong>
              <span>{{ u.email }}</span>
              <small [class.ok]="u.verified">{{ u.verified ? 'Vérifié' : 'Non vérifié' }}</small>
            </div>
            <ion-toggle [checked]="u.verified" [disabled]="busy() === u.id"
                        [attr.aria-label]="'Vérifier ' + u.name"
                        (ionChange)="setVerified(u, $event.detail.checked)"></ion-toggle>
          </div>
        } @empty {
          <p class="msg">Aucun autre utilisateur inscrit.</p>
        }
      } @else if (!error()) {
        <p class="msg"><ion-spinner name="crescent"></ion-spinner></p>
      }
    </section>
  `,
  styles: [`
    section { margin: 12px 16px; padding: 18px; border-radius: 18px; background: var(--ap-card);
      box-shadow: 0 6px 18px #101c2e12; }
    .head { display: flex; align-items: center; justify-content: space-between; gap: 12px; }
    h3 { margin: 0; font-size: 1rem; font-weight: 700; color: var(--ap-ink); }
    .count { padding: 4px 10px; border-radius: 99px; background: var(--ap-warn-bg); color: var(--ap-warn);
      font-size: .75rem; font-weight: 700; }
    .row { display: flex; align-items: center; gap: 12px; padding: 14px 0; border-bottom: 1px solid var(--ap-line); }
    .row:last-child { border-bottom: 0; padding-bottom: 0; }
    .who { display: grid; flex: 1; min-width: 0; gap: 2px; justify-items: start; }
    .who strong { color: var(--ap-ink); overflow-wrap: anywhere; }
    .who span { font-size: .85rem; color: var(--ap-muted); overflow-wrap: anywhere; }
    small { margin-top: 2px; padding: 2px 10px; border-radius: 99px; background: var(--ap-warn-bg); color: var(--ap-warn);
      font-weight: 700; }
    small.ok { background: var(--ap-ok-bg); color: var(--ap-ok); }
    ion-toggle { flex: none; --track-background-checked: #15914a; }
    .msg { margin: 16px 0 0; text-align: center; color: var(--ap-muted); }
    .error { color: var(--ap-err); }
    .retry { display: block; margin: 8px auto 0; min-height: 44px; border: 0; background: none;
      color: var(--ap-accent); font: inherit; font-weight: 700; }
  `]
})
export class AdminUsersComponent {
  private http = inject(HttpClient);
  private toasts = inject(ToastController);

  users = signal<AdminUser[] | null>(null);
  busy = signal('');
  error = signal('');
  pending = computed(() => this.users()?.filter(u => !u.verified).length ?? 0);

  constructor() { this.load(); }

  load(): void {
    this.error.set('');
    this.http.get<AdminUser[]>(`${API_URL}/admin/users`).subscribe({
      // sans le compte admin, les comptes en attente en premier
      next: list => this.users.set(list
        .filter(u => u.role !== 'ADMIN')
        .sort((a, b) => Number(a.verified) - Number(b.verified) || a.name.localeCompare(b.name))),
      error: () => this.error.set('Impossible de charger les utilisateurs.')
    });
  }

  setVerified(user: AdminUser, verified: boolean): void {
    this.busy.set(user.id);
    this.patch(user.id, verified);   // affichage immédiat
    this.http.patch(`${API_URL}/admin/users/${user.id}/verified`, { verified }).subscribe({
      next: () => {
        this.busy.set('');
        void this.notify(verified ? `${user.name} est vérifié` : `${user.name} n’est plus vérifié`);
      },
      error: () => {
        this.busy.set('');
        this.patch(user.id, !verified);   // retour à l'état précédent
        void this.notify('La modification a échoué.');
      }
    });
  }

  private patch(id: string, verified: boolean): void {
    this.users.update(list => list?.map(u => u.id === id ? { ...u, verified } : u) ?? null);
  }

  private async notify(message: string): Promise<void> {
    const toast = await this.toasts.create({ message, duration: 1800, position: 'top' });
    await toast.present();
  }
}