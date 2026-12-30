import { HttpClient, type HttpErrorResponse } from '@angular/common/http';
import { Component, computed, effect, inject, signal, untracked } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import {
  AlertController, IonButton, IonButtons, IonContent, IonFooter, IonHeader, IonIcon, IonInput,
  IonItem, IonItemOption, IonItemOptions, IonItemSliding, IonModal, IonRefresher,
  IonRefresherContent, IonSearchbar, IonSkeletonText, IonTextarea, IonToolbar, ToastController
} from '@ionic/angular';
import { addIcons } from 'ionicons';
import { chevronForward, close, imageOutline, trashOutline } from 'ionicons/icons';
import { catchError, EMPTY, map, mergeMap, Subject } from 'rxjs';

import { API_URL } from '../auth/auth';

interface Piece {
  id: string; ref: string | null; nom: string; marque: string | null; modele: string | null;
  description: string | null; images: { id: string }[];
  anneeDebut: number | null; anneeFin: number | null; generation: string | null;
  confiance: number | null; status: string;
}

@Component({
  selector: 'app-tab2',
  imports: [ReactiveFormsModule, IonButton, IonButtons, IonContent, IonFooter, IonHeader, IonIcon,
    IonInput, IonItem, IonItemOption, IonItemOptions, IonItemSliding, IonModal, IonRefresher,
    IonRefresherContent, IonSearchbar, IonSkeletonText, IonTextarea, IonToolbar],
  template: `
    <ion-header class="ion-no-border">
      <ion-toolbar>
        <div class="page-title">
          <h1>Mes pièces</h1>
          @if (pieces().length) {
            @let restantes = filters()[2].count;
            <p [class.pending]="restantes">
              <span class="dot" aria-hidden="true"></span>
              {{ restantes ? restantes + ' à valider' : 'Tout est validé' }}
            </p>
          }
        </div>
        <ion-searchbar placeholder="Nom, marque, modèle ou réf." inputmode="search" enterkeyhint="search"
                       [debounce]="200" (ionInput)="query.set($event.detail.value ?? ''); limit.set(50)"></ion-searchbar>
        @if (query().trim()) {
          <p class="results" role="status">{{ visible().length }} résultat{{ visible().length > 1 ? 's' : '' }}</p>
        }
        <div class="stats" role="group" aria-label="Filtrer les pièces">
          <span class="thumb-pill" aria-hidden="true" [style.transform]="'translateX(' + position() * 100 + '%)'"></span>
          @for (f of filters(); track f.value) {
            <button type="button" [class.on]="filter() === f.value" [attr.aria-pressed]="filter() === f.value"
                    (click)="filter.set(f.value); limit.set(50)">
              <span>{{ f.label }}</span><strong>{{ f.count }}</strong>
            </button>
          }
        </div>
      </ion-toolbar>
    </ion-header>

    <ion-content>
      <ion-refresher slot="fixed" (ionRefresh)="load($event)">
        <ion-refresher-content></ion-refresher-content>
      </ion-refresher>

      @if (error() && !selected()) { <p class="msg error" role="alert">{{ error() }}</p> }

      @if (loading() && !pieces().length) {
        @for (i of [1, 2, 3, 4]; track i) {
          <div class="skeleton"><ion-skeleton-text [animated]="true"></ion-skeleton-text></div>
        }
      } @else if (!visible().length) {
        <p class="msg">{{ pieces().length ? 'Aucun résultat. Changez la recherche ou le filtre.'
          : 'Aucune pièce. Scannez-en une depuis l’accueil.' }}</p>
      }

      @for (p of shown(); track p.id) {
        <ion-item-sliding #row>
          <ion-item button lines="none" [detail]="false" (click)="open(p)">
            <div class="thumb" slot="start">
              @if (images()[p.images[0]?.id ?? '']; as src) { <img [src]="src" [alt]="p.nom"> }
              @else { <ion-icon name="image-outline"></ion-icon> }
            </div>
            <div class="info">
              <h2>{{ p.nom }}</h2>
              <p>{{ p.marque || 'Marque inconnue' }} {{ p.modele }}</p>
              <div class="chips">
                <span [class]="p.status === 'VALIDATED' ? 'ok' : 'todo'">
                  {{ p.status === 'VALIDATED' ? 'Validée' : 'À valider' }}
                </span>
                @if (p.ref) { <span>Réf. {{ p.ref }}</span> }
              </div>
            </div>
            <ion-icon slot="end" name="chevron-forward"></ion-icon>
          </ion-item>
          <ion-item-options side="end">
            <ion-item-option color="danger" (click)="row.close(); confirmRemove(p)">
              <ion-icon slot="top" name="trash-outline"></ion-icon>
              {{ p.status === 'VALIDATED' ? 'Supprimer' : 'Rejeter' }}
            </ion-item-option>
          </ion-item-options>
        </ion-item-sliding>
      }

      @if (shown().length < visible().length) {
        <div style="display: flex; justify-content: center; margin: 16px 16px 32px;">
          <ion-button fill="outline" style="--border-radius: 14px; min-height: 48px;" (click)="more()">
            Voir plus de pièces
          </ion-button>
        </div>
      }

      <ion-modal [isOpen]="!!selected()" (didDismiss)="selected.set(null)">
        <ng-template>
          <ion-header class="ion-no-border">
            <ion-toolbar>
              <h3>Fiche pièce</h3>
              <ion-buttons slot="end">
                <ion-button aria-label="Fermer" (click)="selected.set(null)">
                  <ion-icon slot="icon-only" name="close"></ion-icon>
                </ion-button>
              </ion-buttons>
            </ion-toolbar>
          </ion-header>
          <ion-content>
            @if (selected(); as p) {
              <figure class="hero">
                @if (images()[photo()]; as src) { <img [src]="src" [alt]="p.nom"> }
                @else { <ion-icon name="image-outline"></ion-icon> }
                @if (p.images.length > 1) { <figcaption>{{ rang(p) }} / {{ p.images.length }}</figcaption> }
              </figure>
              @if (p.images.length > 1) {
                <div class="strip">
                  @for (img of p.images; track img.id; let i = $index) {
                    <button type="button" [class.on]="photo() === img.id" [attr.aria-label]="'Photo ' + (i + 1)"
                            [attr.aria-pressed]="photo() === img.id" (click)="photo.set(img.id)">
                      @if (images()[img.id]; as src) { <img [src]="src" alt=""> }
                    </button>
                  }
                </div>
              }
              <div class="title">
                <h2>{{ p.nom }}</h2>
                <span [class]="p.status === 'VALIDATED' ? 'ok' : 'todo'">
                  {{ p.status === 'VALIDATED' ? 'Validée' : 'À valider' }}
                </span>
              </div>
              @if (p.confiance !== null) {
                <div class="confidence" [attr.data-level]="niveau(p.confiance).code">
                  <div class="head">
                    <span>Confiance de l’analyse</span>
                    <strong>{{ p.confiance.toFixed(1) }} %</strong>
                  </div>
                  <div class="gauge" role="meter" aria-label="Confiance de l’analyse" aria-valuemin="0"
                       aria-valuemax="100" [attr.aria-valuenow]="p.confiance">
                    <div class="fill" [style.width.%]="p.confiance"></div>
                    <i style="left: 70%"></i><i style="left: 85%"></i>
                  </div>
                  <div class="legend">
                    <b>{{ niveau(p.confiance).label }}</b><span>{{ niveau(p.confiance).conseil }}</span>
                  </div>
                </div>
              }
              <form [formGroup]="form" (ngSubmit)="save(p)">
                <section>
                  <h4>Identification</h4>
                  <ion-input label="Nom *" labelPlacement="stacked" fill="outline" formControlName="nom" [maxlength]="100"></ion-input>
                  <ion-input label="Marque *" labelPlacement="stacked" fill="outline" formControlName="marque" [maxlength]="100"></ion-input>
                  <div class="row">
                    <ion-input label="Modèle" labelPlacement="stacked" fill="outline" formControlName="modele" [maxlength]="100"></ion-input>
                    <ion-input label="Référence" labelPlacement="stacked" fill="outline" formControlName="ref" [maxlength]="100"></ion-input>
                  </div>
                </section>
                <section>
                  <h4>Compatibilité</h4>
                  <div class="row">
                    <ion-input label="Année début" labelPlacement="stacked" fill="outline" type="number" inputmode="numeric" formControlName="anneeDebut"></ion-input>
                    <ion-input label="Année fin" labelPlacement="stacked" fill="outline" type="number" inputmode="numeric" formControlName="anneeFin"></ion-input>
                  </div>
                  <ion-input label="Génération" labelPlacement="stacked" fill="outline" formControlName="generation" [maxlength]="50"></ion-input>
                </section>
                <section>
                  <h4>Description</h4>
                  <ion-textarea aria-label="Description" fill="outline" [autoGrow]="true" formControlName="description"></ion-textarea>
                </section>
              </form>
            }
          </ion-content>
          @if (selected(); as p) {
            <ion-footer class="ion-no-border">
              @if (error()) { <p class="msg error" role="alert">{{ error() }}</p> }
              <div class="actions">
                <ion-button fill="outline" color="danger" [disabled]="busy()" (click)="confirmRemove(p)">
                  {{ p.status === 'VALIDATED' ? 'Supprimer' : 'Rejeter' }}
                </ion-button>
                <ion-button class="main" [disabled]="form.invalid || busy()" (click)="save(p)">
                  {{ busy() ? 'Patientez…' : p.status === 'VALIDATED' ? 'Enregistrer' : 'Valider la pièce' }}
                </ion-button>
              </div>
            </ion-footer>
          }
        </ng-template>
      </ion-modal>
    </ion-content>
  `,
  styles: [`
    ion-toolbar { --background: var(--ap-soft); }
    ion-content { --background: var(--ap-bg); }
    .page-title { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 8px;
      padding: 14px 16px 4px; }
    h1 { position: relative; margin: 0; padding-bottom: 8px; font-size: 2.1rem; font-weight: 800;
      letter-spacing: -.03em; color: var(--ap-ink); }
    h1::after { content: ""; position: absolute; left: 0; bottom: 0; width: 44px; height: 5px; border-radius: 99px;
      background: #1652d9; animation: draw .6s cubic-bezier(.2, .8, .2, 1); }
    .page-title p { display: flex; align-items: center; gap: 8px; margin: 0; padding: 6px 12px; border-radius: 99px;
      background: var(--ap-card); color: var(--ap-ok); font-size: .82rem; font-weight: 700; }
    .page-title p.pending { color: var(--ap-warn); }
    .dot { width: 8px; height: 8px; border-radius: 50%; background: currentColor; }
    .pending .dot { animation: pulse 1.6s ease-in-out 3; }
    @keyframes draw { from { width: 0; } }
    @keyframes pulse { 50% { opacity: .3; transform: scale(1.5); } }
    @media (prefers-reduced-motion: reduce) { h1::after, .pending .dot { animation: none; } }
    h3 { margin: 0 16px; font-size: 1.2rem; font-weight: 800; color: var(--ap-ink); }
    ion-searchbar { --background: var(--ap-card); --border-radius: 16px; --box-shadow: 0 4px 14px #101c2e14;
      --color: var(--ap-ink); --placeholder-color: var(--ap-muted); --placeholder-opacity: 1; --icon-color: var(--ap-accent);
      --clear-button-color: var(--ap-muted); min-height: 64px; padding: 8px 16px; border-radius: 20px; }
    ion-searchbar.searchbar-has-focus { --box-shadow: 0 0 0 2px #1652d9, 0 6px 18px #1652d933; }
    .results { margin: 0 20px 6px; font-size: .82rem; color: var(--ap-muted); }
    button { font: inherit; }
    .strip { display: flex; gap: 10px; overflow-x: auto; padding: 4px 16px 10px; }
    .stats { position: relative; display: grid; grid-template-columns: repeat(3, 1fr); margin: 4px 16px 12px;
      padding: 4px; border-radius: 16px; background: var(--ap-card); }
    .thumb-pill { position: absolute; top: 4px; bottom: 4px; left: 4px; width: calc((100% - 8px) / 3);
      border-radius: 12px; background: #1652d9; box-shadow: 0 4px 12px #1652d955;
      transition: transform .35s cubic-bezier(.3, 1.2, .4, 1); }
    .stats button { position: relative; display: flex; align-items: center; justify-content: center; gap: 6px;
      min-width: 0; min-height: 44px; padding: 0 4px; border: 0; border-radius: 12px; background: none;
      color: var(--ap-muted); font-size: .85rem; font-weight: 700; white-space: nowrap; transition: color .25s, transform .15s; }
    .stats button:active { transform: scale(.95); }
    .stats button:focus-visible { outline: 2px solid var(--ap-ink); }
    .stats strong { min-width: 22px; padding: 1px 6px; border-radius: 99px; background: var(--ap-soft);
      color: var(--ap-ink); font-size: .75rem; font-variant-numeric: tabular-nums; }
    .stats button.on { color: #fff; }
    .stats button.on strong { background: var(--ap-card); color: var(--ap-accent); }
    @media (prefers-reduced-motion: reduce) { .thumb-pill, .stats button { transition: none; } }

    ion-item-sliding { margin: 12px 16px; border-radius: 18px; box-shadow: 0 6px 18px #101c2e12; }
    ion-item { --background: var(--ap-card); --padding-start: 10px; --inner-padding-end: 10px; }
    .thumb { display: grid; place-items: center; width: 92px; height: 92px; margin: 10px 12px 10px 0;
      overflow: hidden; border-radius: 14px; background: var(--ap-soft); color: var(--ap-accent); font-size: 28px; }
    .thumb img { width: 100%; height: 100%; object-fit: cover; }
    .info { min-width: 0; flex: 1; padding: 10px 0; }
    .info h2 { margin: 0; font-size: 1.05rem; font-weight: 700; color: var(--ap-ink);
      white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
    .info p { margin: 4px 0 8px; font-size: .88rem; color: var(--ap-muted); }
    .chips { display: flex; flex-wrap: wrap; gap: 6px; }
    .chips span { padding: 3px 10px; border-radius: 99px; background: var(--ap-chip); color: var(--ap-muted); font-size: .75rem; }
    .chips .ok { background: var(--ap-ok-bg); color: var(--ap-ok); font-weight: 700; }
    .chips .todo { background: var(--ap-warn-bg); color: var(--ap-warn); font-weight: 700; }
    .skeleton { margin: 12px 16px; }
    .skeleton ion-skeleton-text { height: 112px; border-radius: 18px; }
    .msg { margin: 16px; text-align: center; color: var(--ap-muted); }
    .error { color: var(--ap-err); }

    .hero { position: relative; display: flex; align-items: center; justify-content: center; height: 240px;
      margin: 12px 16px; overflow: hidden; border-radius: 20px; background: var(--ap-card); color: var(--ap-accent); font-size: 40px; }
    .hero img { width: 100%; height: 100%; object-fit: contain; }
    .hero figcaption { position: absolute; right: 10px; bottom: 10px; padding: 3px 10px; border-radius: 99px;
      background: #101c2ecc; color: #fff; font-size: .75rem; }
    .strip button { flex: none; width: 64px; height: 64px; padding: 0; overflow: hidden;
      border: 2px solid transparent; border-radius: 12px; background: var(--ap-card); }
    .strip button.on { border-color: #1652d9; }
    .strip img { width: 100%; height: 100%; object-fit: cover; }
    .title { display: flex; align-items: flex-start; justify-content: space-between; gap: 12px; margin: 4px 20px 12px; }
    .title h2 { margin: 0; font-size: 1.3rem; font-weight: 800; color: var(--ap-ink); }
    .title span { flex: none; padding: 4px 12px; border-radius: 99px; font-size: .78rem; font-weight: 700; }
    .title .ok { background: var(--ap-ok-bg); color: var(--ap-ok); }
    .title .todo { background: var(--ap-warn-bg); color: var(--ap-warn); }
    .confidence, section { margin: 12px 16px; padding: 16px; border-radius: 18px; background: var(--ap-card); }
    .confidence { --tone: #15914a; --ink: var(--ap-ok); }
    .confidence[data-level="mid"] { --tone: #e0a100; --ink: var(--ap-warn); }
    .confidence[data-level="low"] { --tone: #e8590c; --ink: var(--ap-warn); }
    .head { display: flex; align-items: baseline; justify-content: space-between; color: var(--ap-ink); }
    .head strong { font-size: 1.7rem; font-weight: 800; color: var(--ink); font-variant-numeric: tabular-nums; }
    .gauge { position: relative; height: 12px; margin: 10px 0 12px; overflow: hidden; border-radius: 99px;
      background: var(--ap-line); }
    .fill { height: 100%; border-radius: 99px; background: var(--tone);
      transition: width .6s ease; animation: grow .9s cubic-bezier(.2, .8, .2, 1); }
    .gauge i { position: absolute; top: 0; bottom: 0; width: 2px; background: var(--ap-card); }
    .legend { display: flex; flex-wrap: wrap; gap: 4px 8px; font-size: .84rem; color: var(--ap-muted); }
    .legend b { color: var(--ink); }
    @keyframes grow { from { width: 0; } }
    @media (prefers-reduced-motion: reduce) { .fill { animation: none; transition: none; } }
    section { display: grid; gap: 14px; }
    h4 { margin: 0; font-size: 1rem; font-weight: 700; color: var(--ap-ink); }
    ion-input, ion-textarea { --border-radius: 12px; }
    .row { display: grid; grid-template-columns: 1fr 1fr; gap: 10px; }
    ion-footer { background: var(--ap-card); box-shadow: 0 -8px 24px #101c2e14;
      padding: 8px 16px calc(env(safe-area-inset-bottom) + 8px); }
    .actions { display: flex; gap: 10px; }
    .actions ion-button { --border-radius: 14px; min-height: 48px; margin: 0; }
    .actions .main { flex: 1; }
  `]
})
export class Tab2Page {
  private http = inject(HttpClient);
  private alerts = inject(AlertController);
  private toasts = inject(ToastController);

  pieces = signal<Piece[]>([]);
  images = signal<Record<string, string>>({});   // clé : id de l'image
  query = signal('');
  filter = signal('ALL');
  limit = signal(50);
  selected = signal<Piece | null>(null);
  photo = signal('');
  loading = signal(false);
  busy = signal(false);
  error = signal('');
  private requested = new Set<string>();
  private queue = new Subject<{ pieceId: string; imageId: string }>();

  form = inject(FormBuilder).nonNullable.group({
    nom: ['', Validators.required], marque: ['', Validators.required], modele: '', ref: '',
    anneeDebut: '', anneeFin: '', generation: '', description: ''
  });

  filters = computed(() => [
    { value: 'ALL', label: 'Toutes' },
    { value: 'VALIDATED', label: 'Validées' },
    { value: 'PENDING_VALIDATION', label: 'À valider' }
  ].map(f => ({ ...f, count: this.pieces().filter(p => f.value === 'ALL' || p.status === f.value).length })));

  visible = computed(() => {
    // chaque mot doit être trouvé, sans tenir compte des accents ni de l'ordre
    const words = this.normalize(this.query()).split(/\s+/).filter(Boolean);
    return this.pieces()
      .filter(p => this.filter() === 'ALL' || p.status === this.filter())
      .filter(p => {
        const text = this.normalize([p.nom, p.marque, p.modele, p.ref].join(' '));
        return words.every(w => text.includes(w));
      });
  });
  shown = computed(() => this.visible().slice(0, this.limit()));
  position = computed(() => this.filters().findIndex(f => f.value === this.filter()));

  constructor() {
    addIcons({ chevronForward, close, imageOutline, trashOutline });

    // 3 images au maximum en même temps
    this.queue.pipe(
      mergeMap(({ pieceId, imageId }) =>
        this.http.get(`${API_URL}/pieces/${pieceId}/images/${imageId}/thumb`, { responseType: 'blob' }).pipe(
          map(blob => ({ imageId, blob })),
          catchError(() => { this.requested.delete(imageId); return EMPTY; })
        ), 3),
      takeUntilDestroyed()
    ).subscribe(({ imageId, blob }) =>
      this.images.update(m => ({ ...m, [imageId]: URL.createObjectURL(blob) })));

    effect(() => {
      const list = this.shown();
      const piece = this.selected();
      untracked(() => {
        list.forEach(p => this.loadImage(p.id, p.images[0]?.id));
        piece?.images.forEach(img => this.loadImage(piece.id, img.id));
      });
    });
  }

  // recharge à chaque ouverture de l'onglet
  ionViewWillEnter(): void { this.load(); }

  load(event?: CustomEvent): void {
    const done = () => {
      this.loading.set(false);
      (event?.target as HTMLIonRefresherElement | undefined)?.complete();
    };
    this.loading.set(true);
    this.error.set('');
    this.http.get<Piece[]>(`${API_URL}/pieces`).subscribe({
      next: list => { this.pieces.set(list.filter(p => p.status !== 'REJECTED')); done(); },
      error: () => { this.error.set('Impossible de charger vos pièces.'); done(); }
    });
  }

  more(): void {
    this.limit.update(n => n + 50);
  }

  niveau(score: number): { code: string; label: string; conseil: string } {
    if (score >= 85) return { code: 'high', label: 'Élevée', conseil: 'Un contrôle rapide suffit.' };
    if (score >= 70) return { code: 'mid', label: 'Moyenne', conseil: 'Vérifiez la référence et le modèle.' };
    return { code: 'low', label: 'Faible', conseil: 'Vérifiez tous les champs avant de valider.' };
  }

  rang(p: Piece): number {
    return p.images.findIndex(img => img.id === this.photo()) + 1;
  }

  private normalize(value: string): string {
    return value.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase();
  }

  open(p: Piece): void {
    this.error.set('');
    this.form.reset({
      nom: p.nom, marque: p.marque ?? '', modele: p.modele ?? '', ref: p.ref ?? '',
      anneeDebut: String(p.anneeDebut ?? ''), anneeFin: String(p.anneeFin ?? ''),
      generation: p.generation ?? '', description: p.description ?? ''
    });
    this.photo.set(p.images[0]?.id ?? '');
    this.selected.set(p);
  }

  save(p: Piece): void {
    if (this.form.invalid || this.busy()) return;
    const v = this.form.getRawValue();
    const body = { ...v, anneeDebut: Number(v.anneeDebut) || null, anneeFin: Number(v.anneeFin) || null };
    if (body.anneeDebut && body.anneeFin && body.anneeFin < body.anneeDebut) {
      this.error.set('L’année de fin doit être après l’année de début.');
      return;
    }
    const pending = p.status !== 'VALIDATED';
    this.busy.set(true);
    this.error.set('');
    const request = pending
      ? this.http.post<Piece>(`${API_URL}/pieces/${p.id}/validate`, body)
      : this.http.put<Piece>(`${API_URL}/pieces/${p.id}`, body);
    request.subscribe({
      next: saved => {
        this.pieces.update(list => list.map(x => x.id === saved.id ? saved : x));
        this.busy.set(false);
        void this.notify(pending ? 'Pièce validée' : 'Modifications enregistrées');
        // après une validation, on passe à la pièce suivante à valider
        const next = pending ? this.pieces().find(x => x.status === 'PENDING_VALIDATION') : undefined;
        if (next) this.open(next); else this.selected.set(null);
      },
      error: (e: HttpErrorResponse) => {
        this.busy.set(false);
        this.error.set(e.status !== 409 ? 'L’enregistrement a échoué.'
          : pending ? 'Cette pièce a déjà été traitée.' : 'Cette référence est déjà utilisée.');
      }
    });
  }

  async confirmRemove(p: Piece): Promise<void> {
    const pending = p.status !== 'VALIDATED';
    const alert = await this.alerts.create({
      header: pending ? 'Rejeter la pièce ?' : 'Supprimer la pièce ?',
      message: p.nom,
      buttons: [
        { text: 'Annuler', role: 'cancel' },
        { text: pending ? 'Rejeter' : 'Supprimer', role: 'destructive', handler: () => { this.remove(p); } }
      ]
    });
    await alert.present();
  }

  private remove(p: Piece): void {
    const request = p.status === 'VALIDATED'
      ? this.http.delete(`${API_URL}/pieces/${p.id}`)
      : this.http.post(`${API_URL}/pieces/${p.id}/reject`, {});
    request.subscribe({
      next: () => {
        this.pieces.update(list => list.filter(x => x.id !== p.id));
        this.selected.set(null);
        void this.notify(p.status === 'VALIDATED' ? 'Pièce supprimée' : 'Pièce rejetée');
      },
      error: () => this.error.set('L’opération a échoué.')
    });
  }

  private async notify(message: string): Promise<void> {
    const toast = await this.toasts.create({ message, duration: 1800, position: 'top' });
    await toast.present();
  }

  private loadImage(pieceId: string, imageId?: string): void {
    if (!imageId || this.requested.has(imageId)) return;
    this.requested.add(imageId);
    this.queue.next({ pieceId, imageId });
  }
}