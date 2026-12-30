import { Component, type OnDestroy, inject, input, signal } from '@angular/core';
import { IonContent, IonHeader, IonToolbar, NavController } from '@ionic/angular';

@Component({
  selector: 'app-auth-layout',
  imports: [IonContent , IonHeader, IonToolbar],
  template: `
  <ion-header class="ion-no-border">
  <ion-toolbar>
    <header>
      <svg viewBox="0 0 64 64" aria-hidden="true">
        <rect width="64" height="64" rx="16" fill="#1652d9"/>
        <path d="M11 21V11h10M43 11h10v10M53 43v10H43M21 53H11V43" fill="none" stroke="#fff" stroke-width="3.5" stroke-linecap="round"/>
        <path d="M32 17l13 7.5v15L32 47l-13-7.5v-15z" fill="#fff"/>
        <circle cx="32" cy="32" r="6.5" fill="#1652d9"/>
        <circle cx="49" cy="15" r="5" fill="#f97316"/>
      </svg>
      <div><strong>Auto<em>Part</em></strong><small>INTELLIGENCE</small></div>
    </header>
  </ion-toolbar>
</ion-header>
<ion-content>
  <div class="wrap">

        <nav>
          <button type="button" [class.on]="active() === 'login'" (click)="go('/login')">Connexion</button>
          <button type="button" [class.on]="active() === 'register'" (click)="go('/register')">Inscription</button>
        </nav>

        <ng-content />

        
      </div>
    </ion-content>
  `,
  styles: [`
    :host { display: flex; flex-direction: column; height: 100%; }
    ion-toolbar { --background: var(--ap-soft); }
ion-content { --background: linear-gradient(180deg, var(--ap-soft), var(--ap-card) 45%); }
.wrap { max-width: 440px; margin: 0 auto;
  padding: 16px 20px calc(env(safe-area-inset-bottom) + 24px); }
header { display: flex; justify-content: center; align-items: center; gap: 12px; padding: 8px 16px; }
    header svg { width: 52px; height: 52px; }
    header strong { display: block; font-size: 1.6rem; color: var(--ap-ink); }
    header small { letter-spacing: .3em; color: var(--ap-muted); font-size: .65rem; }
    em { font-style: normal; color: var(--ap-accent); }
    nav { display: flex; gap: 4px; padding: 4px; margin-bottom: 20px; background: var(--ap-chip); border-radius: 14px; }
    nav button { flex: 1; min-height: 44px; border: 0; border-radius: 11px; background: none;
      font: inherit; font-weight: 600; color: var(--ap-muted); }
    nav button.on { background: var(--ap-card); color: var(--ap-accent); box-shadow: 0 2px 8px #101c2e1f; }
    section { margin-top: 36px; text-align: center; }
    h2 { font-size: 1.5rem; font-weight: 800; color: var(--ap-ink); }
    .stage { position: relative; margin: 16px 0; }
    .stage svg { display: block; width: 100%; }
    .body { fill: #fff; stroke: var(--ap-ink); stroke-width: 4; stroke-dasharray: 1; animation: draw 1.8s ease both; }
    .spot { position: absolute; width: 20px; height: 20px; padding: 0; transform: translate(-50%, -50%);
      border: 3px solid #fff; border-radius: 50%; background: #1652d9; box-shadow: 0 2px 8px #1652d980; }
    .spot::before { content: ''; position: absolute; inset: -8px; }
    .spot.on { width: 26px; height: 26px; background: #f97316; }
    article { text-align: left; padding: 14px 18px; background: var(--ap-card); border-radius: 16px;
      border-left: 5px solid #1652d9; box-shadow: 0 12px 30px #101c2e14; }
    article small { color: var(--ap-accent); font-weight: 600; }
    h3 { margin: 4px 0; font-weight: 700; color: var(--ap-ink); }
    p { margin: 0; color: var(--ap-muted); }
    @keyframes draw { from { stroke-dashoffset: 1; } }
  `]
})
export class AuthLayoutComponent implements OnDestroy {
  active = input.required<'login' | 'register'>();
  private nav = inject(NavController);

  readonly parts = [
    { name: 'Phare', category: 'Éclairage', role: 'Éclaire la route et rend le véhicule visible.', x: 92, y: 54 },
    { name: 'Batterie', category: 'Électricité', role: 'Alimente le démarrage et les équipements.', x: 82, y: 47 },
    { name: 'Rétroviseur', category: 'Carrosserie', role: 'Permet de surveiller les côtés et l’arrière.', x: 71.5, y: 41 },
    { name: 'Disque de frein', category: 'Freinage', role: 'Ralentit la roue avec l’aide des plaquettes.', x: 78.3, y: 70 },
    { name: 'Amortisseur', category: 'Suspension', role: 'Stabilise le véhicule sur les irrégularités.', x: 24, y: 57 },
    { name: 'Échappement', category: 'Moteur', role: 'Évacue les gaz et réduit le bruit.', x: 8, y: 67 }
  ];
  index = signal(0);
  private timer = setInterval(() => this.index.update(i => (i + 1) % this.parts.length), 3500);

  go(url: string): void { this.nav.navigateRoot(url, { animated: false }); }
  select(i: number): void { clearInterval(this.timer); this.index.set(i); }
  ngOnDestroy(): void { clearInterval(this.timer); }
}