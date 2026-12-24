import { Component, OnInit, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { Analysis, AnalysisService, PartResult } from './analysis.service';
import { TopbarComponent } from './topbar.component';

@Component({
  selector: 'app-results',
  standalone: true,
  imports: [RouterLink, TopbarComponent],
  template: `
    <app-topbar />
    <main>
      <div class="head">
        <div>
          <h1>Résultats de l’analyse</h1>
          @if (data(); as d) {
            <p class="sub">{{ d.result.succeeded }} sur {{ d.result.total }} pièce(s) identifiée(s)</p>
          }
        </div>
        <a class="new" routerLink="/home">+ Nouvelle analyse</a>
      </div>

      @if (error()) { <div class="alert" role="alert">{{ error() }}</div> }

      @if (data(); as d) {
        <div class="grid">
          @for (item of d.result.items; track item.index) {
            @let r = item.result;
            <article [class.high]="r.decision === 'HIGH_CONFIDENCE' && !r.fallbackUsed">
              @if (previews[item.index]) {
                <img [src]="previews[item.index]" [alt]="r.name || 'Pièce analysée'">
              }
              <div class="body">
                @if (r.success) {
                  <span class="badge">{{ decision(r) }}</span>
                  <h2>{{ r.name || 'Pièce non nommée' }}</h2>

                  <dl>
                    @if (r.brand) { <div><dt>Marque</dt><dd>{{ r.brand }}</dd></div> }
                    @if (r.model) { <div><dt>Modèle</dt><dd>{{ r.model }}</dd></div> }
                    @if (years(r); as y) { <div><dt>Années</dt><dd>{{ y }}</dd></div> }
                  </dl>

                  @if (r.confidence !== null) {
                    <div class="score">
                      <span>Score de confiance</span>
                      <strong>{{ percent(r.confidence) }} %</strong>
                    </div>
                    <div class="track" aria-hidden="true">
                      <span [style.width.%]="percent(r.confidence)"></span>
                    </div>
                  }

                  @if (r.description) { <p class="desc">{{ r.description }}</p> }
                  @for (w of r.warnings; track $index) { <p class="warn">{{ w }}</p> }

               
                } @else {
                  <h2>Analyse impossible</h2>
                  <p class="warn">{{ r.warnings?.join(' ') }}</p>
                }
              </div>
            </article>
          }
        </div>
      } @else if (!error()) {
        <p class="sub">Chargement…</p>
      }
    </main>
  `,
  styles: [`
    :host { display: block; min-height: 100vh; background: #f6f8fc; color: #101c2e; }
    main { max-width: 1100px; margin: 0 auto; padding: 40px 20px; }
    .head { display: flex; flex-wrap: wrap; justify-content: space-between; align-items: center;
      gap: 12px; margin-bottom: 24px; }
    h1 { margin: 0; }
    .sub { margin: 6px 0 0; color: #5a6779; }
    a { color: #1652d9; font-weight: 600; }
    .new { padding: 12px 18px; border-radius: 12px; background: #1652d9; color: #fff; text-decoration: none; }
    .alert { padding: 12px 16px; border-radius: 12px; background: #fff1f0; color: #a61b14; }
    .grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(min(320px, 100%), 1fr)); gap: 24px; }
    article { --accent: #a15c00; --soft: #fff4e2; overflow: hidden; background: #fff;
      border: 1px solid #e3e9f3; border-radius: 18px; box-shadow: 0 10px 30px #101c2e0f;
      transition: transform .2s, box-shadow .2s; animation: rise .4s ease; }
    article.high { --accent: #12803c; --soft: #e6f6ec; }
    article:hover { transform: translateY(-4px); box-shadow: 0 18px 44px #101c2e1f; }
    img { display: block; width: 100%; height: 220px; object-fit: contain; background: #eef2f9; }
    .body { padding: 20px; }
    .badge { display: inline-block; padding: 4px 12px; border-radius: 99px; background: var(--soft);
      color: var(--accent); font-size: .8rem; font-weight: 700; }
    h2 { margin: 12px 0; font-size: 1.35rem; }
    h2::first-letter { text-transform: uppercase; }
    dl { margin: 0 0 16px; }
    dl div { display: flex; justify-content: space-between; gap: 16px; padding: 8px 0;
      border-bottom: 1px solid #eef2f9; }
    dt { color: #5a6779; }
    dd { margin: 0; font-weight: 600; text-align: right; }
    .score { display: flex; justify-content: space-between; align-items: baseline; }
    .score strong { color: var(--accent); font-size: 1.4rem; }
    .track { height: 8px; margin-top: 6px; overflow: hidden; border-radius: 99px; background: #edf1f8; }
    .track span { display: block; height: 100%; background: var(--accent); }
    .desc { line-height: 1.55; color: #3c4a5f; }
    .warn { padding: 10px 12px; border-radius: 10px; background: #fff4e2; color: #8a4f00; font-size: .9rem; }
    @keyframes rise { from { opacity: 0; transform: translateY(10px); } }
    @media (prefers-reduced-motion: reduce) { * { animation: none !important; transition: none !important; } }
  `]
})
export class ResultsComponent implements OnInit {
  private api = inject(AnalysisService);
  private id = inject(ActivatedRoute).snapshot.paramMap.get('id')!;

  data = signal<Analysis | null>(null);
  error = signal('');
  previews: string[] = [];

  ngOnInit(): void {
    if (this.api.previewsId === this.id) this.previews = this.api.previews;

    if (this.api.last?.analysisId === this.id) {
      this.data.set(this.api.last);
      return;
    }
    this.api.get(this.id).subscribe({
      next: res => this.data.set(res),
      error: () => this.error.set('Impossible de charger cette analyse.')
    });
  }

  percent(score: number): number {
    return Math.round(score * 1000) / 10;
  }

  decision(r: PartResult): string {
    if (r.fallbackUsed) return 'À vérifier';
    if (r.decision === 'HIGH_CONFIDENCE') return '✓ Confiance élevée';
    return r.decision?.replaceAll('_', ' ') ?? 'À vérifier';
  }

  years(r: PartResult): string {
    const c = r.candidates?.find(x => x.selected);
    if (!c?.yearStart) return '';
    return c.yearEnd ? `${c.yearStart} – ${c.yearEnd}` : `Depuis ${c.yearStart}`;
  }
}