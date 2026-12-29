import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Component, ElementRef, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { API_URL } from '../auth/auth.service';
import type { Piece } from './results.component';

export interface PieceDialogData { piece: Piece; image?: string; }
export type PieceDialogResult = { type: 'saved'; piece: Piece } | { type: 'removed'; id: string };

@Component({
  selector: 'app-piece-dialog',
  standalone: true,
  host: {
    '(keydown)': 'shortcut($event)'
  },
  template: `
    <div class="layout">
      @if (busy()) { <i class="bar" aria-hidden="true"></i> }
      @if (done()) { <div class="done" role="status"><b>✓</b>Modifications enregistrées</div> }
      <aside (pointermove)="lens($event)">
        @if (data.image) { <img [src]="data.image" [alt]="p.nom"> } @else { <span>Image indisponible</span> }
        <div class="badges">
          <b>✓ Validée</b>
          @if (p.confiance !== null) { <b>Confiance {{ p.confiance.toFixed(0) }} %</b> }
        </div>
      </aside>

      <form #form (submit)="save($event)" (input)="track()">
        <header>
          <div>
            <h2>{{ p.nom }}</h2>
            <p>{{ p.marque || 'Marque inconnue' }} {{ p.modele }}</p>
          </div>
          <button type="button" class="x" aria-label="Fermer" (click)="close()">✕</button>
        </header>

        <div class="scroll">
          @if (error()) { <p class="alert" role="alert">{{ error() }}</p> }
          <fieldset [disabled]="busy()">
            <label class="full">Nom <input name="nom" required maxlength="150" [value]="p.nom"></label>
            <label>Marque <input name="marque" required maxlength="100" [value]="p.marque ?? ''"></label>
            <label>Modèle <input name="modele" maxlength="100" [value]="p.modele ?? ''"></label>
            <label class="full">Référence
              <span class="row">
                <input #refInput name="ref" maxlength="100" [value]="p.ref ?? ''">
                <button type="button" (click)="copy(refInput.value)">{{ copied() ? 'Copiée ✓' : 'Copier' }}</button>
              </span>
            </label>
            <label>Année début <input name="anneeDebut" type="number" min="1900" max="2100" [value]="p.anneeDebut ?? ''"></label>
            <label>Année fin <input name="anneeFin" type="number" min="1900" max="2100" [value]="p.anneeFin ?? ''"></label>
            <label class="full">Génération <input name="generation" maxlength="100" [value]="p.generation ?? ''"></label>
            <label class="full desc">Description <textarea name="description" rows="6">{{ p.description }}</textarea></label>
          </fieldset>
        </div>

        <footer [class.warn]="ask()">
          @switch (ask()) {
            @case ('delete') {
              <strong role="alert">Supprimer définitivement cette pièce ?</strong>
              <button type="button" (click)="ask.set(null)">Garder</button>
              <button type="button" class="red" [disabled]="busy()" (click)="remove()">Supprimer</button>
            }
            @case ('leave') {
              <strong role="alert">Quitter sans enregistrer ?</strong>
              <button type="button" (click)="ask.set(null)">Continuer</button>
              <button type="button" class="red" (click)="ref.close()">Abandonner</button>
            }
            @default {
              <button type="button" class="danger" [disabled]="busy()" (click)="ask.set('delete')">Supprimer</button>
              <span></span>
              @if (changes()) { <button type="button" [disabled]="busy()" (click)="reset()">Réinitialiser</button> }
              <button class="primary" [disabled]="busy() || !changes()" title="Ctrl + S">
                {{ busy() ? 'En cours…' : 'Enregistrer' }}
              </button>
            }
          }
        </footer>
      </form>
    </div>
  `,
  styles: [`
    :host { display: block; font-family: 'Barlow', 'Segoe UI', system-ui, sans-serif; color: #14161a;
      animation: fade .18s ease-out; }
    @keyframes fade { from { opacity: 0; } }
    .layout { position: relative; display: grid; grid-template-columns: 2fr 3fr; grid-template-rows: minmax(0, 1fr);
      height: min(600px, 88vh); background: #fff; }
    .bar { position: absolute; top: 0; left: 0; z-index: 3; width: 40%; height: 4px; background: #1d4ed8;
      animation: slide 1s ease-in-out infinite; }
    @keyframes slide { from { transform: translateX(-100%); } to { transform: translateX(250%); } }
    .done { position: absolute; inset: 0; z-index: 4; display: grid; place-content: center; justify-items: center;
      gap: 12px; background: #fffffff2; font-weight: 700; animation: pop .3s ease-out; }
    .done b { display: grid; place-items: center; width: 64px; height: 64px; border-radius: 50%;
      background: #15914a; color: #fff; font-size: 2rem; animation: pop .45s cubic-bezier(.2, 1.6, .4, 1); }
    @keyframes pop { from { opacity: 0; transform: scale(.5); } }
    .desc { font-size: .95rem; }
    .desc textarea { min-height: 150px; font-size: 1rem; line-height: 1.6; color: #14161a; resize: vertical; }
    aside { position: relative; overflow: hidden; display: grid; place-items: center; min-height: 0;
      background: radial-gradient(circle at 50% 45%, #fff 30%, #d9f5e4); }
    img { position: absolute; inset: 0; width: 100%; height: 100%; object-fit: contain;
      mix-blend-mode: multiply; transform-origin: var(--x, 50%) var(--y, 50%); transition: transform .25s; }
    aside:hover img { transform: scale(1.7); transition-delay: .35s; cursor: zoom-in; }
    .badges { position: absolute; left: 14px; bottom: 14px; display: flex; flex-wrap: wrap; gap: 6px; }
    .badges b { padding: 5px 11px; border-radius: 99px; background: #15914a; color: #fff; font-size: .75rem; }
    form { display: flex; flex-direction: column; min-width: 0; min-height: 0; }
    header { display: flex; justify-content: space-between; gap: 12px; padding: 14px 18px 8px; }
    h2 { margin: 0; font-size: 1.25rem; line-height: 1.2; }
    header p { margin: 4px 0 0; color: #646a75; font-weight: 600; }
    .scroll { flex: 1; min-height: 0; overflow-y: auto; padding: 4px 18px 14px; }
    fieldset { display: grid; grid-template-columns: 1fr 1fr; gap: 9px; margin: 0; padding: 0; border: 0; }
    .full { grid-column: 1 / -1; }
    label { display: grid; gap: 4px; min-width: 0; font-size: .8rem; font-weight: 600; color: #454b56; }
    input, textarea { box-sizing: border-box; width: 100%; min-width: 0; padding: 7px 10px; font: inherit;
      font-size: .9rem; background: #f5f7fa; border: 1px solid transparent; border-radius: 10px; transition: .2s; }
    input:focus, textarea:focus { background: #fff; border-color: #1d4ed8; box-shadow: 0 0 0 4px #1d4ed824; outline: 0; }
    input:user-invalid { border-color: #b42318; }
    .row { display: flex; gap: 8px; }
    footer { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; padding: 10px 18px;
      border-top: 1px solid #eef1f6; transition: background .2s; }
    footer.warn { background: #fff0ef; }
    footer > span, footer > strong { flex: 1; font-size: .85rem; color: #646a75; }
    footer > strong { color: #a61b14; }
    button { min-height: 40px; padding: 0 15px; font: inherit; font-weight: 600; cursor: pointer;
      background: #fff; border: 1px solid #d5d9e0; border-radius: 10px; transition: .2s; }
    button:hover:not(:disabled) { transform: translateY(-2px); }
    button:focus-visible { outline: 3px solid #1d4ed8; outline-offset: 2px; }
    button:disabled { opacity: .45; cursor: default; }
    .x { flex: none; width: 40px; padding: 0; }
    .primary { background: linear-gradient(135deg, #1e3a8a, #1d4ed8); border: 0; color: #fff; }
    .danger { color: #b42318; }
    .red { background: #b42318; border-color: #b42318; color: #fff; }
    @media (max-width: 700px) {
      .layout { grid-template-columns: 1fr; grid-template-rows: 130px minmax(0, 1fr); height: 85vh; }
    }
    @media (prefers-reduced-motion: reduce) { :host, * { animation: none !important; transition: none !important; } }
  `]
})
export class PieceDialogComponent {
  private http = inject(HttpClient);
  readonly ref = inject<MatDialogRef<PieceDialogComponent, PieceDialogResult>>(MatDialogRef);
  readonly data = inject<PieceDialogData>(MAT_DIALOG_DATA);
  readonly p = this.data.piece;
  private form = viewChild.required<ElementRef<HTMLFormElement>>('form');

  busy = signal(false);
  changes = signal(false);
  ask = signal<'delete' | 'leave' | null>(null);
  copied = signal(false);
  done = signal(false);
  error = signal('');

  constructor() {
    this.ref.backdropClick().pipe(takeUntilDestroyed()).subscribe(() => this.close());
    this.ref.keydownEvents().pipe(takeUntilDestroyed()).subscribe(e => {
      if (e.key === 'Escape') this.close();
    });
  }

  close(): void {
    if (this.busy()) return;
    if (this.ask()) this.ask.set(null);
    else if (this.changes()) this.ask.set('leave');
    else this.ref.close();
  }

  // « Enregistrer » s'active dès qu'un champ change
  track(): void {
    const fields = Array.from(this.form().nativeElement.querySelectorAll<HTMLInputElement>('[name]'));
    this.changes.set(fields.some(f => f.value !== f.defaultValue));
    this.ask.set(null);
  }

  reset(): void {
    this.form().nativeElement.reset();
    this.track();
  }

  shortcut(e: KeyboardEvent): void {
    if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 's') {
      e.preventDefault();
      if (this.changes() && !this.busy()) this.form().nativeElement.requestSubmit();
    }
  }

  lens(e: PointerEvent): void {
    const el = e.currentTarget as HTMLElement;
    const box = el.getBoundingClientRect();
    el.style.setProperty('--x', `${(e.clientX - box.left) / box.width * 100}%`);
    el.style.setProperty('--y', `${(e.clientY - box.top) / box.height * 100}%`);
  }

  copy(text: string): void {
    navigator.clipboard?.writeText(text).then(() => {
      this.copied.set(true);
      setTimeout(() => this.copied.set(false), 1500);
    });
  }

  save(event: Event): void {
    event.preventDefault();
    if (this.busy() || !this.changes()) return;
    const f = new FormData(this.form().nativeElement);
    const body = {
      nom: f.get('nom'), marque: f.get('marque'), modele: f.get('modele'), ref: f.get('ref'),
      description: f.get('description'), generation: f.get('generation'),
      anneeDebut: Number(f.get('anneeDebut')) || null,
      anneeFin: Number(f.get('anneeFin')) || null
    };
    if (body.anneeDebut && body.anneeFin && body.anneeFin < body.anneeDebut) {
      this.error.set('L’année de fin doit être après l’année de début.');
      return;
    }
    this.busy.set(true);
    this.error.set('');
    this.http.put<Piece>(`${API_URL}/pieces/${this.p.id}`, body).subscribe({
      next: piece => {
        this.done.set(true);
        setTimeout(() => this.ref.close({ type: 'saved', piece }), 800);
      },
      error: (e: HttpErrorResponse) => this.fail(e, 'L’enregistrement a échoué. Réessayez.')
    });
  }

  remove(): void {
    this.busy.set(true);
    this.error.set('');
    this.http.delete<void>(`${API_URL}/pieces/${this.p.id}`).subscribe({
      next: () => this.ref.close({ type: 'removed', id: this.p.id }),
      error: (e: HttpErrorResponse) => this.fail(e, 'La suppression a échoué. Réessayez.')
    });
  }

  private fail(e: HttpErrorResponse, message: string): void {
    this.busy.set(false);
    this.ask.set(null);
this.error.set(e.status === 409 ? 'Cette référence est déjà utilisée par une autre pièce.' : message);  }
}