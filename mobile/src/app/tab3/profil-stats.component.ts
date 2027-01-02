import { HttpClient } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { forkJoin } from 'rxjs';

import { API_URL } from '../auth/auth';

interface Piece { id: string; status: string; analysisId: string | null; confiance: number | null; }
interface Vente { pieceId: string; nom: string | null; marque: string | null; prix: number; dateVente: string; }
type Periode = '7' | '30' | 'tout';

@Component({
  selector: 'app-profil-stats',
  template: `
    @if (error()) { <p class="error" role="alert">{{ error() }}</p> }
    @if (data()) {
      <section>
        <h3>Mes ventes</h3>
        <div class="periods" role="group" aria-label="Période">
          @for (p of periodes; track p.id) {
            <button type="button" [class.on]="periode() === p.id" [attr.aria-pressed]="periode() === p.id"
                    (click)="periode.set(p.id); choisi.set(null)">{{ p.label }}</button>
          }
        </div>

        <div class="total" aria-live="polite">
          <strong>{{ dt(resume().total) }}</strong>
          @if (resume().evolution !== null) {
            <span [class.down]="resume().evolution! < 0">
              {{ resume().evolution! >= 0 ? '▲ +' : '▼ ' }}{{ resume().evolution }} %
            </span>
          }
        </div>

        <p class="detail">
          @if (barre(); as b) { {{ b.titre }} : {{ dt(b.total) }}, {{ b.nombre }} vente{{ b.nombre > 1 ? 's' : '' }} }
          @else { {{ periode() === 'tout' ? 'Les 6 derniers mois. ' : '' }}Touchez une barre pour le détail. }
        </p>
        <div class="chart">
          @for (b of barres(); track b.cle) {
            <button type="button" [class.on]="choisi() === b.cle" [attr.aria-label]="b.titre + ', ' + dt(b.total)"
                    (click)="choisi.set(b.cle)">
              <i [style.height.%]="b.hauteur"></i><small>{{ b.label }}</small>
            </button>
          }
        </div>
      </section>

      <div class="tiles">
        <div><span>Pièces vendues</span><strong>{{ resume().nombre }}</strong></div>
        <div><span>Prix moyen</span><strong>{{ dt(resume().moyenne) }}</strong></div>
        <div class="wide">
          <span>Meilleure vente</span>
          <strong>{{ resume().meilleure ? dt(resume().meilleure!.prix) : 'Aucune' }}</strong>
          @if (resume().meilleure; as m) { <span>{{ m.nom || 'Pièce sans nom' }}</span> }
        </div>
      </div>

      @if (marques().length) {
        <section>
          <h3>Meilleures marques</h3>
          @for (m of marques(); track m.nom) {
            <div class="rank">
              <div><b>{{ m.nom }}</b><span>{{ dt(m.total) }}</span></div>
              <div class="track"><i [style.width.%]="m.part"></i></div>
            </div>
          }
        </section>
      }

      <section>
        <h3>Taux De Vente</h3>
        <div class="stock">
          <div class="ring" [style.--part]="stock().taux + '%'"><strong>{{ stock().taux }} %</strong></div>
          <dl>
            <div><dt>Vendues</dt><dd>{{ stock().vendues }}</dd></div>
            <div><dt>Disponibles</dt><dd>{{ stock().disponibles }}</dd></div>
            <div><dt>Ajoutées à la main</dt><dd>{{ stock().manuelles }}</dd></div>
            <div><dt>Analysées par photo</dt><dd>{{ stock().analysees }}</dd></div>
            @if (stock().confiance !== null) {
              <div><dt>Confiance moyenne</dt><dd>{{ stock().confiance }} %</dd></div>
            }
          </dl>
        </div>
      </section>
    }
  `,
  styles: [`
    :host { display: block; }
    section, .tiles > div { border-radius: 18px; background: var(--ap-card); box-shadow: 0 6px 18px #101c2e12; }
    section { margin: 12px 16px; padding: 18px; }
    h3 { margin: 0 0 12px; font-size: 1rem; font-weight: 700; color: var(--ap-ink); }
    button { font: inherit; border: 0; background: none; color: var(--ap-muted); }
    button:focus-visible { outline: 2px solid var(--ap-ink); }
    .periods { display: flex; gap: 4px; padding: 4px; border-radius: 14px; background: var(--ap-chip); }
    .periods button { flex: 1; min-height: 44px; border-radius: 10px; font-size: .84rem; font-weight: 700; }
    .periods button.on { background: #1652d9; color: #fff; }
    .total { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 8px; margin-top: 16px; }
    .total strong { font-size: 2rem; font-weight: 800; color: var(--ap-ink); font-variant-numeric: tabular-nums; }
    .total span { padding: 4px 10px; border-radius: 99px; background: var(--ap-ok-bg); color: var(--ap-ok); font-weight: 700; }
    .total span.down { background: var(--ap-warn-bg); color: var(--ap-warn); }
    .detail { min-height: 2.4em; margin: 6px 0; font-size: .82rem; color: var(--ap-muted); }
    .chart { display: flex; gap: 2px; height: 150px; }
    .chart button { flex: 1; min-width: 0; display: flex; flex-direction: column; justify-content: flex-end;
      align-items: center; gap: 4px; padding: 0; }
    .chart i { width: 100%; max-width: 28px; min-height: 4px; border-radius: 6px; background: var(--ap-pill);
      transition: height .4s ease; }
    .chart button.on i { background: #1652d9; }
    .chart small { height: 1.2em; font-size: .68rem; white-space: nowrap; }
    .tiles { display: grid; grid-template-columns: 1fr 1fr; gap: 10px; margin: 12px 16px; }
    .tiles > div { display: grid; gap: 4px; padding: 14px; }
    .tiles .wide { grid-column: 1 / -1; }
    .tiles span { font-size: .8rem; color: var(--ap-muted); }
    .tiles strong { font-size: 1.25rem; font-weight: 800; color: var(--ap-accent); font-variant-numeric: tabular-nums; }
    .rank { margin-top: 12px; }
    .rank > div:first-child { display: flex; justify-content: space-between; gap: 8px; color: var(--ap-ink); font-size: .9rem; }
    .track { height: 10px; margin-top: 6px; overflow: hidden; border-radius: 99px; background: var(--ap-line); }
    .track i { display: block; height: 100%; border-radius: 99px; background: #1652d9; transition: width .4s ease; }
    .stock { display: flex; flex-wrap: wrap; align-items: center; gap: 18px; }
    .ring { display: grid; place-items: center; width: 110px; height: 110px; margin: 0 auto; border-radius: 50%;
      background: radial-gradient(var(--ap-card) 60%, transparent 61%), conic-gradient(#1652d9 var(--part), var(--ap-line) 0); }
    .ring strong { font-size: 1.3rem; color: var(--ap-ink); }
    dl { flex: 1; min-width: 180px; margin: 0; }
    dl div { display: flex; justify-content: space-between; gap: 8px; padding: 5px 0; font-size: .86rem; }
    dt { color: var(--ap-muted); }
    dd { margin: 0; font-weight: 800; color: var(--ap-ink); }
    .error { margin: 16px; text-align: center; color: var(--ap-err); }
    @media (prefers-reduced-motion: reduce) { .chart i, .track i { transition: none; } }
  `]
})
export class ProfilStatsComponent {
  private http = inject(HttpClient);

  readonly periodes: { id: Periode; label: string }[] = [
    { id: '7', label: '7 jours' }, { id: '30', label: '30 jours' }, { id: 'tout', label: 'Tout' }
  ];
  periode = signal<Periode>('7');
  choisi = signal<string | null>(null);
  data = signal<{ pieces: Piece[]; ventes: Vente[] } | null>(null);
  error = signal('');

  private ventes = computed(() => this.data()?.ventes ?? []);

  resume = computed(() => {
    const periode = this.periode();
    const jours = Number(periode);
    const debut = periode === 'tout' ? 0 : this.ilYa(jours - 1);
    const liste = this.ventes().filter(v => Date.parse(v.dateVente) >= debut);
    const total = this.somme(liste);
    // comparaison avec la période précédente de même durée
    const avant = periode === 'tout' ? 0 : this.somme(this.ventes().filter(v => {
      const t = Date.parse(v.dateVente);
      return t < debut && t >= this.ilYa(2 * jours - 1);
    }));
    return {
      total,
      nombre: liste.length,
      moyenne: liste.length ? total / liste.length : 0,
      meilleure: [...liste].sort((a, b) => b.prix - a.prix)[0],
      evolution: avant ? Math.round((total - avant) * 100 / avant) : null,
      liste
    };
  });

  barres = computed(() => {
    const periode = this.periode();
    const mois = periode === 'tout';
    const n = mois ? 6 : Number(periode);
    const now = new Date();
    const barres = Array.from({ length: n }, (_, i) => {
      const recul = n - 1 - i;
      const d = mois ? new Date(now.getFullYear(), now.getMonth() - recul, 1)
        : new Date(now.getFullYear(), now.getMonth(), now.getDate() - recul);
      const cle = this.cle(d, mois);
      const liste = this.ventes().filter(v => this.cle(new Date(v.dateVente), mois) === cle);
      return {
        cle,
        titre: d.toLocaleDateString('fr-FR', mois ? { month: 'long', year: 'numeric' }
          : { day: 'numeric', month: 'long', year: 'numeric' }),
        label: mois ? d.toLocaleDateString('fr-FR', { month: 'short' })
          : n === 7 ? d.toLocaleDateString('fr-FR', { weekday: 'short' })
          : recul % 7 === 0 ? String(d.getDate()) : '',
        total: this.somme(liste),
        nombre: liste.length,
        hauteur: 0
      };
    });
    const max = Math.max(...barres.map(b => b.total), 1);
    return barres.map(b => ({ ...b, hauteur: b.total * 80 / max }));
  });
  barre = computed(() => this.barres().find(b => b.cle === this.choisi()));

  marques = computed(() => {
    const totaux = new Map<string, number>();
    for (const v of this.resume().liste) {
      const nom = v.marque?.trim().toUpperCase() || 'MARQUE INCONNUE';
      totaux.set(nom, (totaux.get(nom) ?? 0) + v.prix);
    }
    const liste = [...totaux].sort((a, b) => b[1] - a[1]).slice(0, 4);
    return liste.map(([nom, total]) => ({ nom, total, part: total * 100 / liste[0][1] }));
  });

  stock = computed(() => {
    const pieces = (this.data()?.pieces ?? []).filter(p => p.status !== 'REJECTED');
    const vendus = new Set(this.ventes().map(v => v.pieceId));
    const validees = pieces.filter(p => p.status === 'VALIDATED');
    const vendues = validees.filter(p => vendus.has(p.id)).length;
    const scores = pieces.map(p => p.confiance).filter((c): c is number => c !== null);
    return {
      vendues,
      disponibles: validees.length - vendues,
      taux: validees.length ? Math.round(vendues * 100 / validees.length) : 0,
      manuelles: pieces.filter(p => !p.analysisId).length,
      analysees: pieces.filter(p => p.analysisId).length,
      confiance: scores.length ? Math.round(scores.reduce((s, c) => s + c, 0) / scores.length) : null
    };
  });

  constructor() { this.load(); }

  load(): void {
    this.error.set('');
    forkJoin({
      pieces: this.http.get<Piece[]>(`${API_URL}/pieces`),
      ventes: this.http.get<Vente[]>(`${API_URL}/ventes`)
    }).subscribe({
      next: data => this.data.set(data),
      error: () => this.error.set('Impossible de charger les statistiques. Tirez vers le bas pour réessayer.')
    });
  }

  dt(value: number): string {
    return value.toFixed(3).replace('.', ',') + ' DT';
  }

  private somme(liste: Vente[]): number {
    return liste.reduce((s, v) => s + v.prix, 0);
  }

  // minuit, il y a n jours
  private ilYa(n: number): number {
    const d = new Date();
    return new Date(d.getFullYear(), d.getMonth(), d.getDate() - n).getTime();
  }

  private cle(d: Date, mois: boolean): string {
    return `${d.getFullYear()}-${d.getMonth()}` + (mois ? '' : `-${d.getDate()}`);
  }
}