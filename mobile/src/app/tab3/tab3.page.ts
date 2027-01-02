import { HttpClient, type HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal, viewChild } from '@angular/core';
import {
  AlertController, IonButton, IonContent, IonHeader, IonIcon, IonRefresher, IonRefresherContent,
  IonSkeletonText, IonToolbar, NavController, ToastController
} from '@ionic/angular';
import { addIcons } from 'ionicons';
import { copyOutline, logOutOutline, mailOutline } from 'ionicons/icons';

import { AdminUsersComponent } from '../auth/admin-users.component';
import { API_URL, AuthService } from '../auth/auth';
import { VerifiedBadgeComponent } from '../auth/verification';

import { ProfilStatsComponent } from './profil-stats.component';

interface Me {
  name: string;
  email: string;
  verified: boolean;
  role: string;
}

@Component({
  selector: 'app-tab3',
  imports: [IonButton, IonContent, IonHeader, IonIcon, IonRefresher, IonRefresherContent,
    IonSkeletonText, IonToolbar, VerifiedBadgeComponent, AdminUsersComponent,ProfilStatsComponent],
  template: `
    <ion-header class="ion-no-border">
      <ion-toolbar>
        <div class="page-title"><h1>Profil</h1></div>
      </ion-toolbar>
    </ion-header>

    <ion-content>
      <ion-refresher slot="fixed" (ionRefresh)="load($event)">
        <ion-refresher-content></ion-refresher-content>
      </ion-refresher>

      @if (error()) { <p class="msg error" role="alert">{{ error() }}</p> }

      @if (user(); as u) {
        <section class="identity">
          <div class="avatar" aria-hidden="true">{{ initials() }}</div>
          <div class="who">
            <h2>{{ u.name || 'Mon compte' }}</h2>
            <p><ion-icon name="mail-outline" aria-hidden="true"></ion-icon><span>{{ u.email }}</span></p>
          </div>
          <button type="button" class="copy" aria-label="Copier l’adresse e-mail" (click)="copy(u.email)">
            <ion-icon name="copy-outline"></ion-icon>
          </button>
        </section>
        <app-verified-badge [verified]="u.verified" />
        @if (u.role === 'ADMIN') { <app-admin-users /> }
      } @else if (!error()) {
        <div class="skeleton"><ion-skeleton-text [animated]="true"></ion-skeleton-text></div>
      }

      @if (stats(); as s) {
        <section>
          <div class="head">
            <h3>Mes pièces validées</h3>
            <strong>{{ s.percent }} %</strong>
          </div>
          <div class="gauge" role="meter" aria-label="Part des pièces validées" aria-valuemin="0"
               aria-valuemax="100" [attr.aria-valuenow]="s.percent">
            <div class="fill" [style.width.%]="s.percent"></div>
          </div>
          <dl>
            <div><dt>Total</dt><dd>{{ s.total }}</dd></div>
            <div class="ok"><dt>Validées</dt><dd>{{ s.validated }}</dd></div>
            <div class="todo"><dt>À valider</dt><dd>{{ s.pending }}</dd></div>
          </dl>
        </section>
      }
      <app-profil-stats />

      <div class="logout">
        <ion-button expand="block" fill="outline" color="danger" (click)="confirmLogout()">
          <ion-icon slot="start" name="log-out-outline"></ion-icon>Se déconnecter
        </ion-button>
      </div>
    </ion-content>
  `,
  styles: [`
    ion-toolbar { --background: var(--ap-soft); }
    ion-content { --background: var(--ap-bg); }
    .page-title { padding: 14px 16px 10px; }
    h1 { position: relative; margin: 0; padding-bottom: 8px; font-size: 2.1rem; font-weight: 800;
      letter-spacing: -.03em; color: var(--ap-ink); }
    h1::after { content: ""; position: absolute; left: 0; bottom: 0; width: 44px; height: 5px;
      border-radius: 99px; background: #1652d9; animation: grow .6s cubic-bezier(.2, .8, .2, 1); }

    section { margin: 12px 16px; padding: 18px; border-radius: 18px; background: var(--ap-card);
      box-shadow: 0 6px 18px #101c2e12; }
    .identity { display: flex; align-items: center; gap: 14px; }
    .avatar { flex: none; display: grid; place-items: center; width: 68px; height: 68px; border-radius: 20px;
      background: #1652d9; color: #fff; font-size: 1.5rem; font-weight: 800;
      box-shadow: 0 4px 12px #1652d955; }
    .who { flex: 1; min-width: 0; }
    h2 { margin: 0 0 4px; font-size: 1.25rem; font-weight: 800; color: var(--ap-ink); overflow-wrap: anywhere; }
    .who p { display: flex; align-items: center; gap: 6px; margin: 0; font-size: .88rem; color: var(--ap-muted); }
    .who span { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
    .who ion-icon { flex: none; }
    .copy { flex: none; display: grid; place-items: center; width: 44px; height: 44px; border: 0;
      border-radius: 12px; background: var(--ap-soft); color: var(--ap-accent); font-size: 20px; transition: transform .15s; }
    .copy:active { transform: scale(.92); }
    .copy:focus-visible { outline: 2px solid var(--ap-ink); }

    .head { display: flex; align-items: baseline; justify-content: space-between; gap: 12px; }
    h3 { margin: 0; font-size: 1rem; font-weight: 700; color: var(--ap-ink); }
    .head strong { font-size: 1.7rem; font-weight: 800; color: var(--ap-ok); font-variant-numeric: tabular-nums; }
    .gauge { height: 12px; margin: 10px 0 14px; overflow: hidden; border-radius: 99px; background: var(--ap-line); }
    .fill { height: 100%; border-radius: 99px; background: #15914a; transition: width .6s ease;
      animation: grow .9s cubic-bezier(.2, .8, .2, 1); }
    dl { display: grid; grid-template-columns: repeat(3, 1fr); gap: 8px; margin: 0; }
    dl div { padding: 10px; border-radius: 14px; background: var(--ap-chip); text-align: center; color: var(--ap-ink); }
    dl .ok { background: var(--ap-ok-bg); color: var(--ap-ok); }
    dl .todo { background: var(--ap-warn-bg); color: var(--ap-warn); }
    dt { font-size: .75rem; font-weight: 700; }
    dd { margin: 2px 0 0; font-size: 1.4rem; font-weight: 800; font-variant-numeric: tabular-nums; }

    .skeleton { margin: 12px 16px; }
    .skeleton ion-skeleton-text { height: 104px; border-radius: 18px; }
    .msg { margin: 16px; text-align: center; }
    .error { color: var(--ap-err); }
    .logout { margin: 24px 16px; }
    .logout ion-button { --border-radius: 14px; min-height: 48px; }
    @keyframes grow { from { width: 0; } }
    @media (prefers-reduced-motion: reduce) { h1::after, .fill { animation: none; transition: none; } }
  `]
})
export class Tab3Page {
  private http = inject(HttpClient);
  private auth = inject(AuthService);
  private nav = inject(NavController);
  private alerts = inject(AlertController);
  private toasts = inject(ToastController);
  private adminUsers = viewChild(AdminUsersComponent);
  private profilStats = viewChild(ProfilStatsComponent);

  user = signal<Me | null>(null);
  pieces = signal<{ status: string }[] | null>(null);
  error = signal('');

  initials = computed(() => {
    const u = this.user();
    const words = (u?.name || u?.email || '').trim().split(/\s+/);
    return words.slice(0, 2).map(w => w.charAt(0).toUpperCase()).join('');
  });

  stats = computed(() => {
    const list = this.pieces()?.filter(p => p.status !== 'REJECTED');
    if (!list) return null;
    const total = list.length;
    const validated = list.filter(p => p.status === 'VALIDATED').length;
    const pending = list.filter(p => p.status === 'PENDING_VALIDATION').length;
    return { total, validated, pending, percent: total ? Math.floor(validated * 100 / total) : 0 };
  });

  constructor() { addIcons({ copyOutline, logOutOutline, mailOutline }); }

  ionViewWillEnter(): void { this.load(); }

  load(event?: CustomEvent): void {
    const complete = () => (event?.target as HTMLIonRefresherElement | undefined)?.complete();
    this.error.set('');
    this.adminUsers()?.load();
    this.profilStats()?.load();

    this.http.get<Me>(`${API_URL}/users/me`).subscribe({
      next: user => this.user.set(user),
      error: (e: HttpErrorResponse) => {
        complete();
        if (e.status === 401 || e.status === 403) this.logout();
        else this.error.set('Impossible de charger le profil. Tirez vers le bas pour réessayer.');
      }
    });

    this.http.get<{ status: string }[]>(`${API_URL}/pieces`).subscribe({
      next: list => { this.pieces.set(list); complete(); },
      error: () => { this.pieces.set(null); complete(); }
    });
  }

  async copy(email: string): Promise<void> {
    let message = 'Adresse copiée';
    try {
      await navigator.clipboard.writeText(email);
    } catch {
      message = 'Copie impossible';
    }
    const toast = await this.toasts.create({ message, duration: 1800, position: 'top' });
    await toast.present();
  }

  async confirmLogout(): Promise<void> {
    const alert = await this.alerts.create({
      header: 'Se déconnecter ?',
      buttons: [
        { text: 'Annuler', role: 'cancel' },
        { text: 'Déconnexion', role: 'destructive', handler: () => this.logout() }
      ]
    });
    await alert.present();
  }

  private logout(): void {
    this.auth.logout();
    this.nav.navigateRoot('/login');
  }
}