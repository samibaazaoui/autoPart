import { Component, OnDestroy, signal } from '@angular/core';
import { RouterLink, RouterLinkActive } from '@angular/router';
import { LogoComponent } from './logo.component';
@Component({
  selector: 'app-auth-layout',
  standalone: true,
  imports: [RouterLink, RouterLinkActive, LogoComponent],
  template: `
    <header><app-logo /></header>

    <main>
      <section class="card">
        <nav aria-label="Accès au compte">
          <a routerLink="/login" routerLinkActive="on">Connexion</a>
          <a routerLink="/register" routerLinkActive="on">Inscription</a>
        </nav>
        <ng-content />
      </section>

      <section class="explorer">
        <div class="inner">
          <h2>Chaque pièce a <em>son histoire.</em></h2>
          <p>explorer le véhicule.</p>

          <div class="stage">
            <svg viewBox="0 0 600 260" aria-hidden="true">
              <ellipse cx="300" cy="228" rx="270" ry="10" class="shadow"/>
              <path class="body" pathLength="1" d="M40 180V142Q45 125 80 118L160 105Q215 52 275 52H345Q400 55 445 108L525 120Q565 128 565 155V180H515A45 45 0 0 0 425 180H190A45 45 0 0 0 100 180Z"/>
              <path class="glass" d="M182 106Q224 66 275 64H300V106ZM314 64H345Q388 68 424 106H314Z"/>
              @for (x of [145, 470]; track x) {
                <circle [attr.cx]="x" cy="182" r="38" class="tire"/>
                <circle [attr.cx]="x" cy="182" r="20" class="rim"/>
              }
            </svg>

            @for (p of parts; track p.name; let i = $index) {
              <button type="button" class="spot" [class.on]="i === index()"
                      [style.left.%]="p.x" [style.top.%]="p.y"
                      [attr.aria-label]="p.name" [attr.aria-pressed]="i === index()"
                      (click)="select(i)"></button>
            }
          </div>

          @for (p of [parts[index()]]; track p.name) {
            <article>
              <small>{{ p.category }}</small>
              <h3>{{ p.name }}</h3>
              <p>{{ p.role }}</p>
            </article>
          }
        </div>
      </section>
    </main>
  `,
  styles: [`
    :host { display: block; min-height: 100vh; background: #fff; }
    header { display: flex; align-items: center; gap: 10px; height: 76px; padding: 0 5%;
      border-bottom: 1px solid #eef1f6; font-weight: 700; font-size: 1.2rem; }
    .mark { width: 14px; height: 14px; border: 4px solid #1652d9; border-radius: 50%; }
    main { display: grid; grid-template-columns: 1.3fr 1fr; min-height: calc(100vh - 76px); }

    .card { align-self: center; justify-self: center; width: calc(100% - 48px);
      max-width: 420px; padding: 32px 0; }
    nav { display: flex; gap: 4px; margin-bottom: 28px; padding: 4px; background: #f2f5fa; border-radius: 12px; }
    nav a { flex: 1; padding: 10px; text-align: center; text-decoration: none; color: #5a6779;
      font-weight: 600; border-radius: 9px; }
    nav a.on { background: #fff; color: #1652d9; box-shadow: 0 2px 8px #101c2e1a; }

    .explorer { order: -1; display: grid; place-items: center; padding: 40px 5%;
      background: radial-gradient(ellipse at 50% 55%, #eaf1ff, #fff 70%);
      border-right: 1px solid #eef1f6; }
    .inner { width: 100%; max-width: 640px; }
    h2 { margin: 0 0 8px; font-size: clamp(2rem, 3.4vw, 3.2rem); line-height: 1.1; letter-spacing: -.02em; }
    em { display: block; font-style: normal; color: #1652d9; }
    p { margin: 0; color: #5a6779; }

    .stage { position: relative; margin: 32px 0 24px; }
    svg { display: block; width: 100%; }
    .shadow { fill: #101c2e14; }
    .body { fill: #fff; stroke: #101c2e; stroke-width: 3; stroke-linejoin: round;
      stroke-dasharray: 1; animation: draw 1.8s ease both; }
    .glass { fill: #dce8ff; }
    .tire { fill: #101c2e; }
    .rim { fill: #fff; stroke: #aab7c9; stroke-width: 8; stroke-dasharray: 8 5; }
    .spot { position: absolute; width: 22px; height: 22px; padding: 0; transform: translate(-50%, -50%);
      border: 4px solid #fff; border-radius: 50%; background: #1652d9; cursor: pointer;
      box-shadow: 0 2px 10px #1652d980; transition: width .2s, height .2s; }
    .spot:hover { width: 28px; height: 28px; }
    .spot.on { width: 30px; height: 30px; background: #f97316; animation: pulse 1.4s infinite; }

    article { min-height: 122px; padding: 20px 24px; background: #fff; border-radius: 16px;
      border-left: 5px solid #1652d9; box-shadow: 0 20px 50px #101c2e14; animation: rise .35s ease; }
    small { color: #1652d9; font-weight: 600; }
    h3 { margin: 4px 0; font-size: 1.4rem; }

    @keyframes draw { from { stroke-dashoffset: 1; } }
    @keyframes pulse { from { box-shadow: 0 0 0 0 #f9731680; } to { box-shadow: 0 0 0 16px #f9731600; } }
    @keyframes rise { from { opacity: 0; transform: translateY(10px); } }
    @media (max-width: 920px) {
      main { grid-template-columns: 1fr; }
      .explorer { order: 0; border: 0; border-top: 1px solid #eef1f6; padding: 40px 20px; }
    }
    @media (prefers-reduced-motion: reduce) { * { animation: none !important; transition: none !important; } }
  `]
})
export class AuthLayoutComponent implements OnDestroy {
  // x / y : position du point sur le dessin, en %
  readonly parts = [
    { name: 'Phare', category: 'Éclairage', role: 'Éclaire la route et rend le véhicule visible.', x: 92, y: 54 },
    { name: 'Batterie', category: 'Électricité', role: 'Alimente le démarrage et les équipements.', x: 82, y: 47 },
    { name: 'Rétroviseur', category: 'Carrosserie', role: 'Permet de surveiller les côtés et l’arrière.', x: 71.5, y: 41 },
    { name: 'Disque de frein', category: 'Freinage', role: 'Ralentit la roue avec l’aide des plaquettes.', x: 78.3, y: 70 },
    { name: 'Amortisseur', category: 'Suspension', role: 'Stabilise le véhicule sur les irrégularités.', x: 24, y: 57 },
    { name: 'Échappement', category: 'Moteur', role: 'Évacue les gaz et réduit le bruit.', x: 8, y: 67 }
  ];
  readonly index = signal(0);
  private timer = setInterval(
    () => this.index.update(i => (i + 1) % this.parts.length), 3500);

  select(i: number): void {
    clearInterval(this.timer);
    this.index.set(i);
  }

  ngOnDestroy(): void {
    clearInterval(this.timer);
  }
}