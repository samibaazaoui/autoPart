import { DatePipe } from '@angular/common';
import { HttpClient } from '@angular/common/http';
import { Component, computed, effect, inject, signal, untracked } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import {
  AlertController, IonButton, IonContent, IonHeader, IonIcon, IonItem, IonItemOption, IonItemOptions,
  IonItemSliding, IonRefresher, IonRefresherContent, IonSearchbar, IonToolbar
} from '@ionic/angular';
import { addIcons } from 'ionicons';
import { timeOutline, trashOutline } from 'ionicons/icons';
import { catchError, EMPTY, map, mergeMap, Subject } from 'rxjs';

import { API_URL } from '../auth/auth';

import { VenteDialogComponent } from './vente-dialog';

interface Vente {
  id: string; pieceId: string; nom: string | null; marque: string | null; modele: string | null;
  ref: string | null; imageUrl: string | null; prix: number; dateVente: string;
}

interface Jour {
  cle: string; titre: string; date: string; nombre: number; total: number; ventes: Vente[];
}

@Component({
  selector: 'app-vente',
  imports: [DatePipe, VenteDialogComponent, IonButton, IonContent, IonHeader, IonIcon, IonItem, IonItemOption,
    IonItemOptions, IonItemSliding, IonRefresher, IonRefresherContent, IonSearchbar, IonToolbar],
  template: `
    <ion-header class="ion-no-border">
      <ion-toolbar>
        <div class="title">
          <h1>Ventes</h1>
        </div>
        <ion-searchbar placeholder="Nom, marque, modèle ou réf." [debounce]="200"
          (ionInput)="query.set($event.detail.value ?? ''); limit.set(50)"></ion-searchbar>
      </ion-toolbar>
    </ion-header>

    <ion-content>
      <ion-refresher slot="fixed" (ionRefresh)="load($event)">
        <ion-refresher-content></ion-refresher-content>
      </ion-refresher>
      @if (error() && !edited()) { <p class="msg" role="alert">{{ error() }}</p> }
      @if (query().trim() && !visible().length) { <p class="msg">Aucun résultat.</p> }

      @for (jour of jours(); track jour.cle) {
        <section>
          <div class="day">
            <div>
              <h3>{{ jour.titre }}</h3>
              @if (jour.date) { <span>{{ jour.date }}</span> }
            </div>
          </div>

          @if (!jour.nombre) { <p class="none">Aucune vente aujourd’hui.</p> }

          @for (v of jour.ventes; track v.id) {
            <ion-item-sliding #row>
              <ion-item button lines="none" [detail]="false" (click)="edit(v)">
                <div class="thumb" slot="start">
                  <img [src]="images()[v.id] || 'assets/logo.png'" [alt]="v.nom ?? ''">
                </div>
                <div class="info">
                  <h2>{{ v.nom || 'Pièce sans nom' }}</h2>
                  <p>{{ v.marque || 'Marque inconnue' }} {{ v.modele }}</p>
                  <div class="chips">
                    <span class="sold">Vendue</span>
                    @if (v.ref) { <span>Réf. {{ v.ref }}</span> }
                  </div>
                  <div class="sale">
                    <strong>{{ dt(v.prix) }}</strong>
                    <time [attr.datetime]="v.dateVente">
                      <ion-icon name="time-outline" aria-hidden="true"></ion-icon>
                      {{ v.dateVente | date: 'HH:mm' }}
                    </time>
                  </div>
                </div>
              </ion-item>
              <ion-item-options side="end">
                <ion-item-option color="danger" (click)="row.close(); confirmCancel(v)">
                  <ion-icon slot="top" name="trash-outline"></ion-icon>Annuler
                </ion-item-option>
              </ion-item-options>
            </ion-item-sliding>
          }
        </section>
      }

      @if (shown().length < visible().length) {
        <div class="more">
          <ion-button fill="outline" (click)="more()">Voir plus de ventes</ion-button>
        </div>
      }

      <app-vente-dialog [cible]="cible()" [busy]="busy()" [error]="error()"
        (confirmed)="update($event)" (closed)="edited.set(null)"></app-vente-dialog>
    </ion-content>
  `,
  styles: [`
    ion-toolbar { --background: var(--ap-soft); }
    ion-content { --background: var(--ap-bg); }
    .title { padding: 14px 16px 4px; }
    h1 { margin: 0; font-size: 2.1rem; font-weight: 800; color: var(--ap-ink); }
    ion-searchbar { --background: var(--ap-card); --border-radius: 16px; min-height: 64px; padding: 8px 16px; }

    .day { position: sticky; top: 0; z-index: 10; display: flex; justify-content: space-between; align-items: center;
      gap: 12px; padding: 14px 20px 10px; background: var(--ap-bg); }
    h3 { margin: 0; font-size: 1.25rem; font-weight: 800; color: var(--ap-ink); }
    .day span { font-size: .82rem; color: var(--ap-muted); }
    .sum { display: grid; justify-items: end; }
    .sum strong { font-size: 1.05rem; font-variant-numeric: tabular-nums; }
    .none { margin: 0 16px 8px; padding: 18px; border: 2px dashed var(--ap-line); border-radius: 18px;
      text-align: center; color: var(--ap-muted); }

    ion-item-sliding { margin: 0 16px 12px; border-radius: 18px; box-shadow: 0 6px 18px #101c2e12; }
    ion-item { --background: var(--ap-card); --padding-start: 10px; }
    .thumb { width: 92px; height: 92px; margin: 10px 12px 10px 0; overflow: hidden; border-radius: 14px; }
    img { width: 100%; height: 100%; object-fit: cover; }
    .info { min-width: 0; flex: 1; padding: 10px 0; }
    h2 { margin: 0; font-size: 1.05rem; font-weight: 700; color: var(--ap-ink);
      white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
    .info p { margin: 4px 0 8px; font-size: .88rem; color: var(--ap-muted); }
    .chips { display: flex; flex-wrap: wrap; gap: 6px; }
    .chips span { padding: 3px 10px; border-radius: 99px; background: var(--ap-chip); color: var(--ap-muted); font-size: .75rem; }
    .chips .sold { background: #fff1f1; color: #c0392b; font-weight: 700; }
    @media (prefers-color-scheme: dark) { .chips .sold { background: #3a1c20; color: #ffaaa3; } }
    .sale { display: flex; flex-wrap: wrap; justify-content: space-between; align-items: center; gap: 4px; margin-top: 8px; }
    strong { font-size: 0.9rem; color: var(--ap-accent); }
    time { display: inline-flex; align-items: center; gap: 4px; padding: 3px 10px; border-radius: 99px;
      background: var(--ap-chip); color: var(--ap-muted); font-size: .8rem; font-variant-numeric: tabular-nums; }
    .more { display: flex; justify-content: center; margin: 8px 16px 32px; }
    .more ion-button { --border-radius: 14px; min-height: 48px; }
    .msg { margin: 24px 16px; text-align: center; color: var(--ap-muted); }
  `]
})
export class VentePage {
  private http = inject(HttpClient);
  private alerts = inject(AlertController);

  ventes = signal<Vente[]>([]);
  images = signal<Record<string, string>>({});   // clé : id de la vente
  query = signal('');
  limit = signal(50);
  edited = signal<Vente | null>(null);
  busy = signal(false);
  error = signal('');
  private today = signal(new Date());
  private requested = new Set<string>();
  private queue = new Subject<Vente>();

  // les plus récentes d'abord
  visible = computed(() => {
    const words = this.normalize(this.query()).split(/\s+/).filter(Boolean);
    return this.ventes()
      .filter(v => {
        const text = this.normalize([v.nom, v.marque, v.modele, v.ref].join(' '));
        return words.every(w => text.includes(w));
      })
      .sort((a, b) => Date.parse(b.dateVente) - Date.parse(a.dateVente));
  });
  shown = computed(() => this.visible().slice(0, this.limit()));

  jours = computed(() => {
    const today = this.today();
    const hier = new Date(today.getFullYear(), today.getMonth(), today.getDate() - 1);
    const jours: Jour[] = [];
    const parCle = new Map<string, Jour>();
    const creer = (date: Date): Jour => {
      const cle = date.toDateString();
      let jour = parCle.get(cle);
      if (!jour) {
        const complet = date.toLocaleDateString('fr-FR', {
          weekday: 'long', day: 'numeric', month: 'long',
          year: 'numeric'        });
        const titre = cle === today.toDateString() ? 'Aujourd’hui'
          : cle === hier.toDateString() ? 'Hier' : '';
        jour = {
          cle, titre: titre || complet.charAt(0).toUpperCase() + complet.slice(1),
          date: titre ? complet : '', nombre: 0, total: 0, ventes: []
        };
        parCle.set(cle, jour);
        jours.push(jour);
      }
      return jour;
    };

    if (!this.query().trim()) creer(today);
    this.shown().forEach(v => creer(new Date(v.dateVente)).ventes.push(v));
    // les totaux comptent toute la journée, même les ventes pas encore affichées
    for (const v of this.visible()) {
      const jour = parCle.get(new Date(v.dateVente).toDateString());
      if (jour) { jour.nombre++; jour.total += v.prix; }
    }
    return jours;
  });

  cible = computed(() => {
    const v = this.edited();
    return v ? { nom: v.nom || 'Pièce sans nom', detail: v.ref ? 'Réf. ' + v.ref : '', prix: v.prix } : null;
  });

  constructor() {
    addIcons({ timeOutline, trashOutline });

    // 3 images au maximum en même temps
    this.queue.pipe(
      mergeMap(v => {
        const url = API_URL + v.imageUrl!.replace(/^\/api/, '').replace(/file$/, 'thumb');
        return this.http.get(url, { responseType: 'blob' }).pipe(
          map(blob => ({ id: v.id, blob })),
          catchError(() => { this.requested.delete(v.id); return EMPTY; })
        );
      }, 3),
      takeUntilDestroyed()
    ).subscribe(({ id, blob }) => this.images.update(m => ({ ...m, [id]: URL.createObjectURL(blob) })));

    effect(() => {
      const list = this.shown();
      untracked(() => list.forEach(v => this.loadImage(v)));
    });
  }

  ionViewWillEnter(): void { this.load(); }

  load(event?: CustomEvent): void {
    const done = () => (event?.target as HTMLIonRefresherElement | undefined)?.complete();
    this.error.set('');
    this.today.set(new Date());
    this.http.get<Vente[]>(`${API_URL}/ventes`).subscribe({
      next: list => { this.ventes.set(list); done(); },
      error: () => { this.error.set('Impossible de charger vos ventes.'); done(); }
    });
  }

  more(): void {
    this.limit.update(n => n + 50);
  }

  dt(value: number): string {
    return value.toFixed(3).replace('.', ',') + ' DT';
  }

  edit(v: Vente): void {
    this.error.set('');
    this.edited.set(v);
  }

  update(prix: number): void {
    const v = this.edited();
    if (!v) return;
    this.busy.set(true);
    this.http.put<Vente>(`${API_URL}/ventes/${v.id}`, { prix }).subscribe({
      next: saved => {
        this.ventes.update(list => list.map(x => x.id === saved.id ? saved : x));
        this.busy.set(false);
        this.edited.set(null);
      },
      error: () => { this.busy.set(false); this.error.set('La modification a échoué.'); }
    });
  }

  async confirmCancel(v: Vente): Promise<void> {
    const alert = await this.alerts.create({
      header: 'Annuler la vente ?',
      message: v.nom || 'Pièce sans nom',
      buttons: [
        { text: 'Non', role: 'cancel' },
        { text: 'Oui', role: 'destructive', handler: () => {
          this.http.delete(`${API_URL}/ventes/${v.id}`).subscribe({
            next: () => this.ventes.update(list => list.filter(x => x.id !== v.id)),
            error: () => this.error.set('L’annulation a échoué.')
          });
        } }
      ]
    });
    await alert.present();
  }

  private loadImage(v: Vente): void {
    if (!v.imageUrl || this.requested.has(v.id)) return;
    this.requested.add(v.id);
    this.queue.next(v);
  }

  private normalize(value: string): string {
    return value.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase();
  }
}