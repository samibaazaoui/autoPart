import { HttpClient, type HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, type OnDestroy, signal, viewChild } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule } from '@angular/forms';
import {
  IonBackButton, IonButton, IonButtons, IonContent, IonFooter, IonHeader, IonIcon, IonInput,
  IonTextarea, IonToolbar, NavController, ToastController
} from '@ionic/angular';
import { addIcons } from 'ionicons';
import {
  barcodeOutline, calendarOutline, cameraOutline, carOutline, carSportOutline, checkmarkCircle,
  close, gitBranchOutline, imagesOutline, pricetagOutline
} from 'ionicons/icons';
import { catchError, firstValueFrom, of } from 'rxjs';

import { API_URL } from '../auth/auth';

import { pieceSaved } from './piece-events';

type Key = 'nom' | 'marque' | 'modele' | 'ref' | 'anneeDebut' | 'anneeFin' | 'generation';
interface Champ { key: Key; label: string; icon: string; hint: string; max?: number; number?: boolean; half?: boolean; }

@Component({
  selector: 'app-piece-new',
  imports: [ReactiveFormsModule, IonBackButton, IonButton, IonButtons, IonContent, IonFooter,
    IonHeader, IonIcon, IonInput, IonTextarea, IonToolbar],
  template: `
    <ion-header class="ion-no-border">
      <ion-toolbar>
        <ion-buttons slot="start"><ion-back-button defaultHref="/" text=""></ion-back-button></ion-buttons>
        <h1>Nouvelle pièce</h1>
      </ion-toolbar>
      <ion-toolbar>
        <div class="summary">
          <strong>{{ value().nom?.trim() || 'Pièce sans nom' }}</strong>
          <span>{{ filled() }} / 8 champs</span>
        </div>
        <div class="bar" aria-hidden="true"><i [style.width.%]="filled() * 12.5"></i></div>
      </ion-toolbar>
    </ion-header>

    <ion-content>
      <section>
        <h4>Photos <small>{{ photos().length }} / 10</small></h4>
        <div class="pick">
          <button type="button" (click)="camera.click()">
            <ion-icon name="camera-outline"></ion-icon>Scanner
          </button>
          <button type="button" (click)="gallery.click()">
            <ion-icon name="images-outline"></ion-icon>Importer
          </button>
        </div>
        <input #camera hidden type="file" accept="image/*" capture="environment" (change)="add($event)">
        <input #gallery hidden type="file" accept="image/*" multiple (change)="add($event)">
        @if (photos().length) {
          <div class="strip">
            @for (p of photos(); track p.url) {
              <figure>
                <img [src]="p.url" alt="Photo {{ $index + 1 }}">
                <button type="button" class="del" aria-label="Retirer la photo" (click)="remove(p.url)">
                  <ion-icon name="close"></ion-icon>
                </button>
              </figure>
            }
          </div>
        }
      </section>

      <form [formGroup]="form">
        @for (s of sections; track s.titre) {
          <section>
            <h4>{{ s.titre }}</h4>
            <div class="grid">
              @for (c of s.champs; track c.key) {
                <div [class.half]="c.half">
                  <ion-input [formControlName]="c.key" [label]="c.label" labelPlacement="stacked" fill="outline"
                    [placeholder]="c.hint" [type]="c.number ? 'number' : 'text'" [inputmode]="c.number ? 'numeric' : 'text'"
[maxlength]="c.max ?? null" [clearInput]="true" [class.done]="has(c.key)">                    <ion-icon slot="start" [name]="has(c.key) ? 'checkmark-circle' : c.icon" aria-hidden="true"></ion-icon>
                  </ion-input>
                  @if (c.key === 'marque' && brands().length) {
                    <div class="chips">
                      @for (b of brands(); track b) {
                        <button type="button" (click)="form.controls.marque.setValue(b)">{{ b }}</button>
                      }
                    </div>
                  }
                </div>
              }
            </div>
            @if (s.titre === 'Compatibilité' && yearError()) { <p class="error" role="alert">{{ yearError() }}</p> }
          </section>
        }
        <section>
          <h4>Description <small>{{ value().description?.length || 0 }} / 2000</small></h4>
          <ion-textarea aria-label="Description" fill="outline" [autoGrow]="true" [rows]="3" [maxlength]="2000"
            placeholder="État, côté de montage, remarques…" formControlName="description"></ion-textarea>
        </section>
      </form>
    </ion-content>

    <ion-footer class="ion-no-border">
      @if (error()) { <p class="error" role="alert">{{ error() }}</p> }
      <div class="actions">
        <ion-button fill="outline" [disabled]="!canSave()" (click)="save(true)">Ajouter une autre</ion-button>
        <ion-button class="main" [disabled]="!canSave()" (click)="save(false)">
          {{ busy() ? 'Enregistrement…' : 'Enregistrer' }}
        </ion-button>
      </div>
    </ion-footer>
  `,
  styles: [`
    ion-toolbar { --background: var(--ap-soft); }
    ion-content { --background: var(--ap-bg); }
    h1 { margin: 0; padding: 0 8px; font-size: 1.4rem; font-weight: 800; color: var(--ap-ink); }
    .summary { display: flex; justify-content: space-between; gap: 12px; padding: 0 20px 8px; color: var(--ap-ink); }
    .summary strong { overflow: hidden; white-space: nowrap; text-overflow: ellipsis; }
    .summary span { flex: none; color: var(--ap-muted); font-size: .82rem; }
    .bar { height: 5px; margin: 0 20px 8px; overflow: hidden; border-radius: 99px; background: var(--ap-line); }
    .bar i { display: block; height: 100%; background: #1652d9; transition: width .3s ease; }
    section { display: grid; gap: 14px; margin: 12px 16px; padding: 16px; border-radius: 18px; background: var(--ap-card); }
    h4 { display: flex; justify-content: space-between; margin: 0; font-size: 1rem; font-weight: 700; color: var(--ap-ink); }
    small { color: var(--ap-muted); font-weight: 600; }
    .grid, .pick { display: grid; grid-template-columns: 1fr 1fr; gap: 12px 10px; }
    .grid > div { grid-column: 1 / -1; min-width: 0; }
    .grid > .half { grid-column: auto; }
    ion-input, ion-textarea { --border-radius: 14px; --background: var(--ap-bg); --border-color: var(--ap-line);
      --highlight-color-focused: #1652d9; }
    ion-input { min-height: 58px; }
    ion-input ion-icon { color: var(--ap-muted); font-size: 20px; transition: color .2s; }
    ion-input.done { --border-color: var(--ap-accent); }
    ion-input.done ion-icon { color: var(--ap-accent); }
    .chips { display: flex; gap: 8px; overflow-x: auto; padding-top: 8px; }
    .chips button { flex: none; min-height: 36px; padding: 0 14px; border: 0; border-radius: 99px; font: inherit;
      font-size: .82rem; font-weight: 700; background: var(--ap-chip); color: var(--ap-ink); }
    .pick button { display: grid; justify-items: center; gap: 8px; padding: 18px 8px; font: inherit; font-weight: 700;
      border: 2px dashed var(--ap-accent); border-radius: 16px; background: var(--ap-soft); color: var(--ap-accent); }
    button:active { transform: scale(.96); }
    .pick ion-icon { font-size: 30px; }
    .strip { display: flex; gap: 10px; overflow-x: auto; }
    figure { position: relative; flex: none; width: 92px; height: 92px; margin: 0; animation: pop .25s ease-out; }
    img { width: 100%; height: 100%; object-fit: cover; border-radius: 14px; }
    .del { position: absolute; top: 4px; right: 4px; display: grid; place-items: center; width: 32px; height: 32px;
      padding: 0; border: 0; border-radius: 50%; background: #101c2ecc; color: #fff; }
    @keyframes pop { from { transform: scale(.8); opacity: 0; } }
    @media (prefers-reduced-motion: reduce) { figure { animation: none; } .bar i { transition: none; } }
    ion-footer { background: var(--ap-card); box-shadow: 0 -8px 24px #101c2e14;
      padding: 8px 16px calc(env(safe-area-inset-bottom) + 8px); }
    .actions { display: flex; gap: 10px; }
    .actions ion-button { --border-radius: 14px; min-height: 48px; margin: 0; }
    .actions .main { flex: 1; }
    .error { margin: 0 0 6px; text-align: center; font-size: .86rem; color: var(--ap-err); }
  `]
})
export class PieceNewPage implements OnDestroy {
  private http = inject(HttpClient);
  private nav = inject(NavController);
  private toasts = inject(ToastController);
  private content = viewChild(IonContent);
  private savedId = '';   // évite un doublon si l'envoi des photos échoue

  readonly sections: { titre: string; champs: Champ[] }[] = [
    { titre: 'Identification', champs: [
      { key: 'nom', label: 'Nom', icon: 'pricetag-outline', hint: 'Ex. Phare avant gauche', max: 100 },
      { key: 'marque', label: 'Marque', icon: 'car-sport-outline', hint: 'Ex. Peugeot', max: 100 },
      { key: 'modele', label: 'Modèle', icon: 'car-outline', hint: 'Ex. 208', max: 100 },
      { key: 'ref', label: 'Référence', icon: 'barcode-outline', hint: 'Code gravé sur la pièce', max: 100 }
    ] },
    { titre: 'Compatibilité', champs: [
      { key: 'anneeDebut', label: 'Année début', icon: 'calendar-outline', hint: '2015', number: true, half: true },
      { key: 'anneeFin', label: 'Année fin', icon: 'calendar-outline', hint: '2019', number: true, half: true },
      { key: 'generation', label: 'Génération', icon: 'git-branch-outline', hint: 'Ex. Phase 2', max: 50 }
    ] }
  ];

  photos = signal<{ file: File; url: string }[]>([]);
  busy = signal(false);
  error = signal('');

  form = inject(FormBuilder).nonNullable.group({
    nom: '', marque: '', modele: '', ref: '', anneeDebut: '', anneeFin: '', generation: '', description: ''
  });
  value = toSignal(this.form.valueChanges, { initialValue: this.form.getRawValue() });

  // marques déjà utilisées, proposées en raccourci
  private known = toSignal(
    this.http.get<{ marque: string | null }[]>(`${API_URL}/pieces`).pipe(catchError(() => of([]))),
    { initialValue: [] as { marque: string | null }[] });

  brands = computed(() => {
    const typed = (this.value().marque ?? '').trim().toLowerCase();
    const all = [...new Set(this.known().map(p => p.marque).filter((m): m is string => !!m))];
    return all.filter(m => m.toLowerCase().includes(typed) && m.toLowerCase() !== typed).slice(0, 6);
  });

  filled = computed(() => Object.values(this.value()).filter(x => String(x ?? '').trim()).length);

  yearError = computed(() => {
    const debut = Number(this.value().anneeDebut) || null;
    const fin = Number(this.value().anneeFin) || null;
    if ([debut, fin].some(y => y !== null && (!Number.isInteger(y) || y < 1900 || y > 2100))) {
      return 'Saisissez une année entre 1900 et 2100.';
    }
    return debut && fin && fin < debut ? 'L’année de fin doit être après l’année de début.' : '';
  });

  canSave = computed(() => !this.busy() && !this.yearError() && (this.filled() > 0 || this.photos().length > 0));

  constructor() {
    addIcons({ barcodeOutline, calendarOutline, cameraOutline, carOutline, carSportOutline, checkmarkCircle,
      close, gitBranchOutline, imagesOutline, pricetagOutline });
  }

  has(key: Key): boolean {
    return !!String(this.value()[key] ?? '').trim();
  }

  add(event: Event): void {
    const input = event.target as HTMLInputElement;
    const files = Array.from(input.files ?? []);
    const free = 10 - this.photos().length;
    this.error.set(files.length > free ? '10 photos au maximum.' : '');
    this.photos.update(list => [...list,
      ...files.slice(0, free).map(file => ({ file, url: URL.createObjectURL(file) }))]);
    input.value = '';
  }

  remove(url: string): void {
    URL.revokeObjectURL(url);
    this.photos.update(list => list.filter(p => p.url !== url));
  }

  async save(another: boolean): Promise<void> {
    if (!this.canSave()) return;
    const v = this.form.getRawValue();
    const body = { ...v, anneeDebut: Number(v.anneeDebut) || null, anneeFin: Number(v.anneeFin) || null };

    this.busy.set(true);
    this.error.set('');
    try {
      const saved = await firstValueFrom(this.savedId
        ? this.http.put<{ id: string }>(`${API_URL}/pieces/${this.savedId}`, body)
        : this.http.post<{ id: string }>(`${API_URL}/pieces`, body));
      this.savedId = saved.id;

      if (this.photos().length) {
        const data = new FormData();
        this.photos().forEach(p => data.append('files', p.file));
        await firstValueFrom(this.http.post(`${API_URL}/pieces/${saved.id}/images`, data));
      }

      const toast = await this.toasts.create({ message: 'Pièce enregistrée', duration: 1800, position: 'top' });
      await toast.present();
      this.reset();
      pieceSaved.next();
      if (another) await this.content()?.scrollToTop(300);
      else this.nav.back();
    } catch (e) {
      this.error.set((e as HttpErrorResponse).status === 409 ? 'Cette référence est déjà utilisée.'
        : this.savedId ? 'Pièce créée, mais les photos n’ont pas été envoyées. Réessayez.'
        : 'L’enregistrement a échoué.');
    } finally {
      this.busy.set(false);
    }
  }

  private reset(): void {
    this.photos().forEach(p => URL.revokeObjectURL(p.url));
    this.photos.set([]);
    this.form.reset();
    this.savedId = '';
  }

  ngOnDestroy(): void {
    this.reset();
  }
}