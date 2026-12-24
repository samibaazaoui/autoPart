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
        <h1>Résultats de l’analyse</h1>
        <a routerLink="/home">Nouvelle analyse</a>
      </div>

      @if (error()) { <div class="alert">{{ error() }}</div> }

      @if (data(); as d) {
        <p class="sub">{{ d.result.succeeded }} sur {{ d.result.total }} pièce(s) identifiée(s)</p>
        <div class="grid">
          @for (item of d.result.items; track item.index) {
            <article>
              @if (previews[item.index]) { <img [src]="previews[item.index]" alt="Pièce analysée"> }
              <div class="body">
                @if (item.result; as r) {
                  @if (r.success) {
                    <h2>{{ r.name || 'Pièce non nommée' }}</h2>
                    @if (r.fallbackUsed) { <span class="check">À vérifier</span> }
                    <dl>
                      @if (r.brand) { <dt>Marque</dt><dd>{{ r.brand }}</dd> }
                      @if (r.model) { <dt>Modèle</dt><dd>{{ r.model }}</dd> }
                      @if (years(r); as y) { <dt>Années</dt><dd>{{ y }}</dd> }
                    </dl>
                    <p>{{ r.description }}</p>
                    @if (r.selectedLensResult; as s) {
                      <a [href]="s.link" target="_blank" rel="noopener">Voir la source ({{ s.source }})</a>
                    }
                  } @else {
                    <h2>Analyse impossible</h2>
                    <p>{{ r.warnings?.join(' ') }}</p>
                  }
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
    main { max-width: 1100px; margin: 0 auto; padding: 40px 20px; }
    .head { display: flex; flex-wrap: wrap; justify-content: space-between; align-items: center; gap: 12px; }
    a { color: #1652d9; font-weight: 600; }
    .grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(min(300px, 100%), 1fr)); gap: 24px; }
    article { overflow: hidden; border: 1px solid #e8edf5; border-radius: 18px;
      box-shadow: 0 14px 40px #101c2e0f; animation: rise .4s ease; }
    img { display: block; width: 100%; height: 210px; object-fit: contain; background: #f6f8fc; }
    .body { padding: 20px; }
    h2 { margin: 0 0 8px; font-size: 1.35rem; text-transform: capitalize; }
    .check { padding: 3px 10px; border-radius: 99px; background: #fff1e0; color: #9a4b00; font-weight: 600; }
    dl { display: grid; grid-template-columns: auto 1fr; gap: 8px 20px; margin: 16px 0; }
    dt { color: #5a6779; }
    dd { margin: 0; font-weight: 600; }
    p { line-height: 1.55; }
    @keyframes rise { from { opacity: 0; transform: translateY(10px); } }
  `]
})
export class ResultsComponent implements OnInit {
  private api = inject(AnalysisService);
  private id = inject(ActivatedRoute).snapshot.paramMap.get('id')!;

  data = signal<Analysis | null>(null);
  error = signal('');
  previews: string[] = [];

  ngOnInit(): void {
    if (this.api.last?.analysisId === this.id) {
      this.data.set(this.api.last);
      this.previews = this.api.previews;
      return;
    }
    this.api.get(this.id).subscribe({
      next: res => this.data.set(res),
      error: () => this.error.set('Impossible de charger cette analyse.')
    });
  }

  years(r: PartResult): string {
    const c = r.candidates?.find(x => x.selected);
    if (!c?.yearStart) return '';
    return c.yearEnd ? `${c.yearStart} – ${c.yearEnd}` : `Depuis ${c.yearStart}`;
  }
}