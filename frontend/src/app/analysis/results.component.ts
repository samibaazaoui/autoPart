import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Component, ElementRef, OnDestroy, OnInit, computed, effect, inject, signal, untracked, viewChild } from '@angular/core';
import { MatDialog } from '@angular/material/dialog';
import { ActivatedRoute } from '@angular/router';
import { API_URL } from '../auth/auth.service';
import { TopbarComponent } from './topbar.component';
import { PageNavComponent } from './.page-nav.component';
import { PieceDialogComponent, PieceDialogData, PieceDialogResult } from './piece-dialog.component';

export interface Piece {
  id: string; ref: string | null; nom: string; marque: string | null; modele: string | null;
  description: string | null; images: { id: string }[];
  anneeDebut: number | null; anneeFin: number | null; generation: string | null;
  confiance: number | null; status: string; analysisId: string | null;
}
type Filter = 'ALL' | 'VALIDATED' | 'PENDING_VALIDATION';

@Component({
  selector: 'app-results',
  standalone: true,
  imports: [TopbarComponent, PageNavComponent],
  template: `
    <app-topbar />
    <app-page-nav />
    <header class="hero">
      <div class="wrap head">
        <div>
          <p>{{ count('ALL') }} pièces</p>
        </div>
      </div>
    </header>

    <main class="wrap">
      <div class="bar">
        <div class="tabs" role="group" aria-label="Filtrer par statut" [style.--i]="activeIndex()">
          @for (f of filters; track f.value) {
            <button type="button" [class.on]="filter() === f.value"
                    [attr.aria-pressed]="filter() === f.value" (click)="filter.set(f.value); limit.set(step)">
              <i class="dot" [attr.data-kind]="f.value" aria-hidden="true"></i>{{ f.label }}
            </button>
          }
        </div>
        <div class="search">
          <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M11 4a7 7 0 1 0 0 14 7 7 0 0 0 0-14zM20 20l-4-4"/></svg>
          <input #s type="search" placeholder="Nom, marque, modèle ou référence" aria-label="Rechercher une pièce"
                 (input)="query.set(s.value); limit.set(step)"
                 (keydown.escape)="s.value = ''; query.set(''); limit.set(step)">
          @if (query()) {
            <span class="found" aria-live="polite">{{ visible().length }} trouvée{{ visible().length > 1 ? 's' : '' }}</span>
            <button type="button" aria-label="Effacer la recherche"
                    (click)="s.value = ''; query.set(''); limit.set(step); s.focus()">✕</button>
          }
        </div>
      </div>

      @if (error()) {
        <div class="alert" role="alert">{{ error() }}
          <button type="button" class="btn" (click)="load()">Réessayer</button>
        </div>
      }

      @if (loading()) {
        <p class="empty">Chargement de vos pièces…</p>
      } @else if (!visible().length && !error()) {
        <p class="empty">
          {{ pieces().length ? 'Aucune pièce ne correspond à ce filtre.'
                             : 'Aucune pièce pour le moment. Lancez une analyse pour en ajouter.' }}
        </p>
      }

      <div class="grid">
        @for (p of shown(); track p.id) {
          @let pending = p.status === 'PENDING_VALIDATION';
          <article [class.pending]="pending">
            <div class="photo">
              @if (images()[p.id]; as src) {
                <img [src]="src" [alt]="p.nom">
                <button type="button" class="zoom" (click)="open(src, p.nom)"
                        [attr.aria-label]="'Agrandir l’image : ' + p.nom" title="Agrandir">
                  <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M9 4H4v5M15 4h5v5M20 15v5h-5M9 20H4v-5"/></svg>
                </button>
              } @else { <span>Image indisponible</span> }
              <em class="chip">{{ pending ? 'À valider' : '✓ Validée' }}</em>
              @if (p.analysisId === analysisId) { <em class="chip new">Nouvelle</em> }
            </div>

            <div class="body">
              <div class="title">
                <div>
                  <h2>
                    @if (pending) { {{ p.nom }} } @else {
                      <button type="button" class="card-open" aria-haspopup="dialog"
                              (click)="openPiece(p)">{{ p.nom }}</button>
                    }
                  </h2>
                  <p class="car">{{ p.marque || 'Marque inconnue' }} {{ p.modele }}</p>
                </div>
                @if (p.confiance !== null) {
                  <div class="gauge" [style.--v]="p.confiance" role="img"
                       [attr.aria-label]="'Confiance ' + p.confiance + ' %'">
                    <span>{{ p.confiance.toFixed(0) }}<small>%</small></span>
                  </div>
                }
              </div>

              <dl>
                <div><dt>Années</dt><dd>{{ years(p) }}</dd></div>
                <div><dt>Génération</dt><dd>{{ p.generation || 'Inconnue' }}</dd></div>
                <div class="full"><dt>Référence</dt><dd>{{ p.ref || 'Non lue' }}</dd></div>
              </dl>

              @if (p.description) { <p class="desc">{{ p.description }}</p> }

              @if (pending) {
                @if (editing() === p.id) {
                  <form (submit)="validate($event, p)">
                    <label>Nom <input name="nom" required maxlength="100" [value]="p.nom"></label>
                    <label>Marque <input name="marque" required maxlength="100" [value]="p.marque ?? ''"></label>
                    <label>Modèle <input name="modele" maxlength="100" [value]="p.modele ?? ''"></label>
                    <label>Référence <input name="ref" maxlength="100" [value]="p.ref ?? ''"></label>
                    <label>Année début <input name="anneeDebut" type="number" min="1900" max="2100" [value]="p.anneeDebut ?? ''"></label>
                    <label>Année fin <input name="anneeFin" type="number" min="1900" max="2100" [value]="p.anneeFin ?? ''"></label>
                    <label>Génération <input name="generation" maxlength="50" [value]="p.generation ?? ''"></label>
                    <div class="actions">
                      <button class="btn primary" [disabled]="busy() === p.id">Valider la pièce</button>
                      <button class="btn" type="button" (click)="editing.set(null)">Annuler</button>
                    </div>
                  </form>
                } @else {
                  <div class="actions">
                    <button class="btn primary" type="button" (click)="editing.set(p.id)">Vérifier</button>
                    <button class="btn danger" type="button" [disabled]="busy() === p.id"
                            (click)="reject(p)">Rejeter</button>
                  </div>
                }
              }
            </div>
          </article>
        }
      </div>

      @if (shown().length < visible().length) {
        <div class="load-more">
          <button type="button" class="btn primary" (click)="limit.set(limit() + step)">
            Afficher plus ({{ shown().length }} / {{ visible().length }})
          </button>
        </div>
      }
    </main>

    <dialog #viewer class="viewer" aria-label="Image agrandie"
            (click)="$event.target === viewer && viewer.close()" (close)="zoomed.set(null)">
      @if (zoomed(); as z) { <img [src]="z.src" [alt]="z.nom"> }
      <button type="button" class="zoom close" (click)="viewer.close()" aria-label="Fermer">
        <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M6 6l12 12M18 6L6 18"/></svg>
      </button>
    </dialog>
  `,
  styles: [`
    :host { --ink: #14161a; --muted: #646a75; --line: #eef1f6; --hot: #1d4ed8; --grad: linear-gradient(135deg, #1e3a8a, #1d4ed8);
      display: block; position: relative; isolation: isolate; min-height: 100vh; color: var(--ink);
      background: #fff; }
    app-topbar { display: block; background: #fff; box-shadow: 0 6px 18px #14161a12; }
    .hero, main { font-family: 'Barlow', 'Segoe UI', system-ui, sans-serif; }
    .wrap { padding-inline: 5%; }
    .hero { padding: 36px 0 20px; }
    .head { display: flex; flex-wrap: wrap; justify-content: space-between; align-items: end; gap: 16px; }
    .head p { margin: 10px 0 0; color: var(--muted); }
    main { padding-bottom: 56px; }
    .bar { position: sticky; top: 10px; z-index: 5; display: flex; flex-wrap: wrap; align-items: center;
      justify-content: space-between; gap: 12px; margin-bottom: 24px; padding: 8px;
      background: #ffffffe0; backdrop-filter: blur(14px); border: 1px solid #e3e7ee;
      border-radius: 18px; box-shadow: 0 10px 30px #14161a14; }
    .tabs { position: relative; display: grid; grid-template-columns: repeat(3, 1fr); padding: 4px;
      flex: 0 1 420px; background: #f1f3f8; border-radius: 13px; }
    /* pastille qui glisse sous l'onglet actif */
    .tabs::before { content: ''; position: absolute; top: 4px; bottom: 4px; left: 4px; width: calc((100% - 8px) / 3);
      border-radius: 10px; background: var(--grad); box-shadow: 0 6px 16px #1d4ed84d;
      transform: translateX(calc(var(--i) * 100%)); transition: transform .35s cubic-bezier(.3, 1.2, .4, 1); }
    .tabs button { position: relative; display: flex; align-items: center; justify-content: center; gap: 7px;
      min-height: 40px; padding: 0 8px; border: 0; border-radius: 10px; background: none;
      font: inherit; font-weight: 600; color: var(--muted); cursor: pointer; transition: color .25s; }
    .tabs button:hover { color: var(--ink); }
    .tabs button.on { color: #fff; }
    .dot { flex: none; width: 8px; height: 8px; border-radius: 50%; background: #9aa3b2; }
    .dot[data-kind=VALIDATED] { background: #22a55b; }
    .dot[data-kind=PENDING_VALIDATION] { background: #e5484d; }
    .tabs button.on .dot { background: #fff; }
    input { box-sizing: border-box; width: 100%; min-height: 38px; padding: 0 12px; font: inherit;
      background: #fff; border: 1px solid var(--line); border-radius: 10px; }
    .search { display: flex; align-items: center; gap: 8px; flex: 1 1 260px; max-width: 420px; min-height: 48px;
      padding: 0 8px 0 14px; background: #fff; border: 1px solid #d9dee8; border-radius: 13px;
      transition: border-color .2s, box-shadow .2s; }
    .search:focus-within { border-color: var(--hot); box-shadow: 0 0 0 4px #1d4ed826; }
    .search svg { flex: none; width: 20px; height: 20px; fill: none; stroke: var(--muted); stroke-width: 2;
      stroke-linecap: round; transition: stroke .2s, transform .2s; }
    .search:focus-within svg { stroke: var(--hot); transform: scale(1.12); }
    .search input { flex: 1; min-width: 0; padding: 0; border: 0; outline: 0; background: none; }
.search input,
.search input:focus,
.search input:focus-visible {
  outline: none !important;
  border: 0 !important;
  box-shadow: none !important;
}
    .search input::-webkit-search-cancel-button { display: none; }
    .found { flex: none; font-size: .8rem; font-weight: 700; color: var(--hot); }
    .search button { flex: none; width: 30px; height: 30px; padding: 0; border: 0; border-radius: 8px;
      background: #f1f3f8; color: var(--muted); cursor: pointer; }
    .search button:hover { background: #e3e7ee; color: var(--ink); }
    :is(button, input, a):focus-visible { outline: 3px solid var(--hot); outline-offset: 2px; }
    .grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(min(250px, 100%), 1fr)); gap: 18px; }
    article { --c: #15914a; --soft: #d9f5e4; position: relative; display: flex; flex-direction: column;
      overflow: hidden; background: linear-gradient(160deg, var(--soft) 0%, #fff 65%);
      border: 1px solid color-mix(in srgb, var(--c) 30%, #fff); border-radius: 18px;
      box-shadow: 0 8px 22px color-mix(in srgb, var(--c) 14%, transparent);
      transition: transform .25s, box-shadow .25s, border-color .25s; animation: rise .4s ease backwards; }
    article:hover { transform: translateY(-8px); border-color: var(--c);
      box-shadow: 0 22px 44px color-mix(in srgb, var(--c) 28%, transparent); }
    article:not(.pending):hover { transform: translateY(-8px) scale(1.025); }
    article.pending { --c: #d92d20; --soft: #ffdeda; }
    article::before { content: ''; position: absolute; inset: 0 0 auto; height: 5px; z-index: 2;
      background: linear-gradient(90deg, var(--c), color-mix(in srgb, var(--c) 25%, #fff)); }
    article::after { content: ''; position: absolute; top: 0; bottom: 0; left: -70%; width: 45%; z-index: 3;
      pointer-events: none; transform: skewX(-20deg);
      background: linear-gradient(90deg, transparent, #ffffffa6, transparent); }
    article:hover::after { left: 130%; transition: left .7s ease; }
    /* toute la carte est cliquable ; le bouton loupe reste au-dessus */
    .card-open { padding: 0; border: 0; background: none; font: inherit; color: inherit; text-align: left; cursor: pointer; }
    .card-open::after { content: ''; position: absolute; inset: 0; z-index: 3; border-radius: 18px; }
    .card-open:focus-visible { outline: none; }
    .card-open:focus-visible::after { outline: 3px solid var(--hot); outline-offset: -3px; }
    h2::first-letter, .card-open::first-letter { text-transform: uppercase; }
    .photo { position: relative; display: grid; place-items: center; height: 150px; overflow: hidden;
      margin: 12px 12px 0; border-radius: 12px; color: var(--muted); background: #fff; }
    img { width: 100%; height: 100%; object-fit: contain; mix-blend-mode: multiply; transition: transform .4s; }
    article:hover img { transform: scale(1.08); }
    .chip { position: absolute; top: 9px; left: 9px; padding: 4px 10px; border-radius: 99px;
      font-style: normal; font-size: .72rem; font-weight: 700; background: var(--c); color: #fff; }
    .chip.new { left: auto; right: 9px; background: var(--hot); }
    .body { display: flex; flex: 1; flex-direction: column; padding: 14px; }
    .title { display: flex; justify-content: space-between; align-items: start; gap: 10px; }
    h2 { margin: 0; font-size: 1.08rem; line-height: 1.25; }
    .car { margin: 5px 0 0; font-size: 1.02rem; font-weight: 600; color: #353b45; }
    .gauge { flex: none; display: grid; place-items: center; width: 64px; height: 64px; color: var(--c);
      border-radius: 50%; background: radial-gradient(#fff 60%, transparent 62%),
        conic-gradient(var(--c) calc(var(--v) * 1%), #ececf0 0); }
    .gauge span { font-size: 1.15rem; font-weight: 700; }
    .gauge small { font-size: .7rem; }
    dl { display: grid; grid-template-columns: 1fr 1fr; gap: 6px; margin: 12px 0 0; }
    dl div { padding: 6px 9px; background: #ffffffcc; border: 1px solid #14161a0f; border-radius: 9px; }
    .full { grid-column: 1 / -1; }
    dt { font-size: .7rem; color: var(--muted); }
    dd { margin: 1px 0 0; font-size: .85rem; font-weight: 600; overflow-wrap: anywhere; }
.desc { margin: 12px 0 0; font-size: .95rem; font-weight: 500; line-height: 1.6; color: #0b0d12; }
    form { display: grid; gap: 8px; margin-top: 12px; }
    label { display: grid; gap: 3px; font-size: .8rem; font-weight: 600; }
    .actions { display: flex; flex-wrap: wrap; gap: 8px; margin-top: auto; padding-top: 12px; }
    .btn { display: inline-flex; align-items: center; min-height: 38px; padding: 0 14px; font: inherit;
      font-weight: 600; text-decoration: none; color: var(--ink); background: #fff; cursor: pointer;
      border: 1px solid var(--line); border-radius: 9px; transition: .2s; }
    .btn:hover:not(:disabled) { border-color: #1e40af; transform: translateY(-2px); }
    .btn.primary { background: var(--grad); border-color: #1e40af; color: #fff; box-shadow: 0 3px 8px #1e40af38; }
    .btn.primary:hover:not(:disabled) { box-shadow: 0 6px 14px #1e40af4d; }
    .btn.danger { color: #b42318; }
    .btn:disabled { opacity: .5; cursor: wait; }
    .load-more { display: flex; justify-content: center; margin-top: 28px; }
    .alert { margin-bottom: 20px; padding: 12px 16px; border-radius: 10px; background: #fff0ef; color: #a61b14; }
    .empty { padding: 48px 0; text-align: center; color: var(--muted); }
    @keyframes rise { from { opacity: 0; transform: translateY(14px); } }
    @media (prefers-reduced-motion: reduce) { * { animation: none !important; transition: none !important; } }
    .zoom { position: absolute; right: 9px; bottom: 9px; z-index: 4; display: grid; place-items: center;
      width: 38px; height: 38px; padding: 0; border: 1px solid #ffffff80; border-radius: 11px;
      background: #14161a59; backdrop-filter: blur(8px); color: #fff; cursor: pointer;
      transition: transform .2s, background .2s; }
    .zoom:hover { background: #14161a99; transform: scale(1.12); }
    .zoom svg { width: 20px; height: 20px; fill: none; stroke: currentColor; stroke-width: 2.2;
      stroke-linecap: round; stroke-linejoin: round; }
    .viewer { width: 96vw; height: 92vh; max-width: none; max-height: none; padding: 0; border: 0;
      border-radius: 16px; overflow: hidden; background: #0b0d12; }
    .viewer::backdrop { background: #0b0d12cc; backdrop-filter: blur(6px); }
    .viewer img { mix-blend-mode: normal; }
    .zoom.close { top: 14px; right: 14px; bottom: auto; }
    ::ng-deep .piece-panel { --mat-dialog-container-shape: 22px; --mdc-dialog-container-shape: 22px; }
  `]
})
export class ResultsComponent implements OnInit, OnDestroy {
  private http = inject(HttpClient);
  private dialog = inject(MatDialog);
  // id de la dernière analyse (facultatif) : sert seulement au badge « Nouvelle »
  readonly analysisId = inject(ActivatedRoute).snapshot.paramMap.get('id');

  readonly filters: { value: Filter; label: string }[] = [
    { value: 'ALL', label: 'Toutes' },
    { value: 'VALIDATED', label: 'Validées' },
    { value: 'PENDING_VALIDATION', label: 'Non validées' }
  ];

  pieces = signal<Piece[]>([]);
  images = signal<Record<string, string>>({});
  filter = signal<Filter>('ALL');
  query = signal('');
  loading = signal(true);
  error = signal('');
  editing = signal<string | null>(null);
  busy = signal<string | null>(null);
  private destroyed = false;
  zoomed = signal<{ src: string; nom: string } | null>(null);
  private viewer = viewChild.required<ElementRef<HTMLDialogElement>>('viewer');

  open(src: string, nom: string): void {
    this.zoomed.set({ src, nom });
    this.viewer().nativeElement.showModal();
  }

  // réservé aux pièces validées : ouverture directe, sans animation de mouvement
  openPiece(piece: Piece): void {
    this.dialog
      .open<PieceDialogComponent, PieceDialogData, PieceDialogResult>(PieceDialogComponent, {
        data: { piece, image: this.images()[piece.id] },
        width: '720px',
        maxWidth: '94vw',
        maxHeight: '90vh',
        panelClass: 'piece-panel',
        disableClose: true, // le dialogue gère lui-même la fermeture
        autoFocus: 'dialog',
        enterAnimationDuration: 0
      })
      .afterClosed()
      .subscribe(result => {
        if (result?.type === 'saved') {
          this.pieces.update(list => list.map(x => x.id === result.piece.id ? result.piece : x));
        } else if (result?.type === 'removed') {
          this.pieces.update(list => list.filter(x => x.id !== result.id));
        }
      });
  }

  activeIndex = computed(() => this.filters.findIndex(f => f.value === this.filter()));

  visible = computed(() => {
    const q = this.query().trim().toLowerCase();
    return this.pieces()
      .filter(p => this.filter() === 'ALL' || p.status === this.filter())
      .filter(p => [p.nom, p.marque, p.modele, p.ref].join(' ').toLowerCase().includes(q))
      // les pièces de la dernière analyse en premier
      .sort((a, b) => Number(b.analysisId === this.analysisId) - Number(a.analysisId === this.analysisId));
  });

  readonly step = 15;
  limit = signal(this.step);
  shown = computed(() => this.visible().slice(0, this.limit()));
  private requested = new Set<string>();

  constructor() {
    // charge seulement les images des cartes affichées
    effect(() => {
      const list = this.shown();
      untracked(() => list.forEach(p => this.loadImage(p)));
    });
  }

  ngOnInit(): void { this.load(); }

  load(): void {
    this.loading.set(true);
    this.error.set('');
    this.http.get<Piece[]>(`${API_URL}/pieces`).subscribe({
      next: list => {
        const shown = list.filter(p => p.status !== 'REJECTED');
        this.pieces.set(shown);
        this.loading.set(false);
      },
      error: () => {
        this.loading.set(false);
        this.error.set('Impossible de charger vos pièces.');
      }
    });
  }

  // HttpClient envoie le token ; une balise <img src> ne le ferait pas
  private loadImage(p: Piece): void {
    const img = p.images[0];
    if (!img || this.requested.has(p.id)) return;
    this.requested.add(p.id);
    this.http.get(`${API_URL}/pieces/${p.id}/images/${img.id}/file`, { responseType: 'blob' })
      .subscribe({
        next: blob => {
          if (this.destroyed) return;
          this.images.update(m => ({ ...m, [p.id]: URL.createObjectURL(blob) }));
        },
        error: () => { this.requested.delete(p.id); }
      });
  }

  count(f: Filter): number {
    return this.pieces().filter(p => f === 'ALL' || p.status === f).length;
  }

  years(p: Piece): string {
    if (p.anneeDebut && p.anneeFin) return `${p.anneeDebut} – ${p.anneeFin}`;
    if (p.anneeDebut) return `Depuis ${p.anneeDebut}`;
    return 'Inconnues';
  }

  validate(event: Event, p: Piece): void {
    event.preventDefault();
    const form = new FormData(event.target as HTMLFormElement);
    const body = {
      nom: form.get('nom'), marque: form.get('marque'), modele: form.get('modele'),
      ref: form.get('ref'), description: p.description,
      anneeDebut: Number(form.get('anneeDebut')) || null,
      anneeFin: Number(form.get('anneeFin')) || null,
      generation: form.get('generation')
    };
    this.busy.set(p.id);
    this.http.post<Piece>(`${API_URL}/pieces/${p.id}/validate`, body).subscribe({
      next: saved => {
        this.pieces.update(list => list.map(x => x.id === saved.id ? saved : x));
        this.editing.set(null);
        this.busy.set(null);
      },
      error: (e: HttpErrorResponse) => this.fail(e, 'La validation a échoué.')
    });
  }

  reject(p: Piece): void {
    this.busy.set(p.id);
    this.http.post<void>(`${API_URL}/pieces/${p.id}/reject`, {}).subscribe({
      next: () => {
        this.pieces.update(list => list.filter(x => x.id !== p.id));
        this.busy.set(null);
      },
      error: (e: HttpErrorResponse) => this.fail(e, 'Le rejet a échoué.')
    });
  }

  private fail(e: HttpErrorResponse, message: string): void {
    this.busy.set(null);
    this.error.set(e.status === 409 ? 'Cette pièce a déjà été traitée.' : message);
  }

  ngOnDestroy(): void {
    this.destroyed = true;
    Object.values(this.images()).forEach(URL.revokeObjectURL);
  }
}