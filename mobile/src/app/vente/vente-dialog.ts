import { Component, computed,type ElementRef, input, output, signal, viewChild } from '@angular/core';
import { IonButton, IonIcon, IonModal, IonSpinner } from '@ionic/angular';
import { addIcons } from 'ionicons';
import { cashOutline, close, createOutline } from 'ionicons/icons';

export interface VenteCible { nom: string; detail: string; prix?: number; }

@Component({
  selector: 'app-vente-dialog',
  imports: [IonButton, IonIcon, IonModal, IonSpinner],
  template: `
    <ion-modal [isOpen]="!!cible()" (willPresent)="start()" (didPresent)="focus()" (didDismiss)="closed.emit()">
      <ng-template>
        <div class="box">
          <header>
            <span class="badge" aria-hidden="true">
              <ion-icon [name]="edit() ? 'create-outline' : 'cash-outline'"></ion-icon>
            </span>
            <div class="who">
              <h2>{{ edit() ? 'Modifier le prix' : step() === 'confirm' ? 'Vendre cette pièce ?' : 'Prix de vente' }}</h2>
              <p>{{ cible()?.nom }}@if (cible()?.detail) {, {{ cible()?.detail }}}</p>
            </div>
            <button type="button" class="close" aria-label="Fermer" [disabled]="busy()" (click)="closed.emit()">
              <ion-icon name="close"></ion-icon>
            </button>
          </header>

          @if (step() === 'confirm') {
            <p class="hint">Elle sera ajoutée à vos ventes après la saisie du prix.</p>
          } @else {
            <div class="step">
              <label class="amount" [class.filled]="prix() !== null">
                <input #field type="text" inputmode="decimal" enterkeyhint="done" autocomplete="off"
                       placeholder="0,000" aria-label="Prix en dinars" [value]="text()"
                       (input)="type($event)" (keydown.enter)="confirm()">
                <span>DT</span>
              </label>

              <div class="quick" role="group" aria-label="Ajouter au prix">
                @for (n of steps; track n) {
                  <button type="button" (click)="plus(n)">+{{ n }}</button>
                }
                <button type="button" class="clear" [disabled]="!text()" (click)="text.set('')">Effacer</button>
              </div>

              @if (edit()) {
                <div class="compare" aria-live="polite">
                  <span>Ancien prix : {{ format(cible()!.prix!) }}</span>
                  @if (ecart(); as e) {
                    <b [class.down]="e < 0">{{ e > 0 ? '+' : '−' }}{{ format(abs(e)) }}</b>
                  }
                </div>
              }
            </div>
          }

          @if (error()) { <p class="error" role="alert">{{ error() }}</p> }

          <div class="actions">
            <ion-button fill="clear" [disabled]="busy()" (click)="closed.emit()">Annuler</ion-button>
            @if (step() === 'confirm') {
              <ion-button class="main" (click)="next()">Saisir le prix</ion-button>
            } @else {
              <ion-button class="main" [disabled]="!ready() || busy()" (click)="confirm()">
                @if (busy()) { <ion-spinner name="crescent"></ion-spinner> }
                @else if (edit()) { Enregistrer }
                @else { Vendre }
              </ion-button>
            }
          </div>
        </div>
      </ng-template>
    </ion-modal>
  `,
  styles: [`
    ion-modal { --height: auto; --width: min(92%, 390px); --border-radius: 24px;
      align-items: flex-start; padding-top: calc(env(safe-area-inset-top, 0px) + 48px); }
    .box { display: grid; gap: 16px; padding: 18px; background: var(--ap-card); color: var(--ap-ink); }
    header { display: flex; align-items: center; gap: 12px; }
    .badge { flex: none; display: grid; place-items: center; width: 46px; height: 46px; border-radius: 14px;
      background: var(--ap-pill); color: var(--ap-accent); font-size: 24px; }
    .who { flex: 1; min-width: 0; }
    h2 { margin: 0; font-size: 1.15rem; font-weight: 800; }
    .who p { margin: 2px 0 0; font-size: .88rem; color: var(--ap-muted); overflow-wrap: anywhere; }
    button { font: inherit; cursor: pointer; }
    button:disabled { opacity: .4; }
    .close { flex: none; display: grid; place-items: center; width: 44px; height: 44px; border: 0;
      border-radius: 50%; background: var(--ap-chip); color: var(--ap-muted); font-size: 22px; }
    .hint { margin: 0; color: var(--ap-muted); line-height: 1.5; }
    .step { display: grid; gap: 12px; animation: enter .25s ease-out; }
    .amount { display: flex; align-items: baseline; justify-content: center; gap: 8px; padding: 18px 16px;
      border: 2px solid var(--ap-line); border-radius: 18px; background: var(--ap-bg);
      transition: border-color .2s; }
    .amount:focus-within, .amount.filled { border-color: var(--ap-accent); }
    input { width: 100%; min-width: 0; border: 0; outline: 0; background: none; text-align: right;
      font: 800 2.6rem/1.1 inherit; font-family: inherit; font-variant-numeric: tabular-nums; color: var(--ap-ink); }
    input::placeholder { color: var(--ap-muted); opacity: .45; }
    .amount span { font-size: 1.2rem; font-weight: 800; color: var(--ap-accent); }
    .quick { display: grid; grid-template-columns: repeat(4, 1fr) auto; gap: 6px; }
    .quick button { min-height: 44px; padding: 0 8px; border: 0; border-radius: 12px; background: var(--ap-chip);
      color: var(--ap-ink); font-size: .9rem; font-weight: 700; transition: transform .12s; }
    .quick button:active { transform: scale(.93); }
    .quick .clear { background: none; color: var(--ap-muted); }
    .compare { display: flex; justify-content: space-between; gap: 8px; font-size: .88rem; color: var(--ap-muted); }
    .compare b { color: var(--ap-ok); }
    .compare b.down { color: var(--ap-warn); }
    .error { margin: 0; padding: 10px 12px; border-radius: 12px; background: var(--ap-err-bg); color: var(--ap-err); }
    .actions { display: flex; gap: 8px; }
    ion-button { --border-radius: 14px; min-height: 50px; margin: 0; font-weight: 700; }
    .main { flex: 1; }
    @keyframes enter { from { opacity: 0; transform: translateY(8px); } }
    @media (prefers-reduced-motion: reduce) { .step { animation: none; } .quick button { transition: none; } }
  `]
})
export class VenteDialogComponent {
  cible = input<VenteCible | null>(null);
  busy = input(false);
  error = input('');
  confirmed = output<number>();
  closed = output<void>();

  readonly steps = [5, 10, 50, 100];
  readonly abs = Math.abs;

  step = signal<'confirm' | 'price'>('confirm');
  text = signal('');
  edit = computed(() => this.cible()?.prix !== undefined);
  prix = computed(() => {
    const n = Number(this.text().replace(',', '.'));
    return n > 0 && n <= 9999999.999 ? n : null;
  });
  ecart = computed(() => {
    const ancien = this.cible()?.prix;
    const prix = this.prix();
    return ancien === undefined || prix === null ? 0 : Math.round((prix - ancien) * 1000) / 1000;
  });
  // en modification, le prix doit avoir changé
  ready = computed(() => this.prix() !== null && (!this.edit() || this.ecart() !== 0));
  private field = viewChild<ElementRef<HTMLInputElement>>('field');

  constructor() {
    addIcons({ cashOutline, close, createOutline });
  }

  start(): void {
    const prix = this.cible()?.prix;
    this.step.set(prix === undefined ? 'confirm' : 'price');
    this.text.set(prix === undefined ? '' : prix.toFixed(3).replace('.', ','));
  }

  next(): void {
    this.step.set('price');
    this.focus();
  }

  focus(): void {
    setTimeout(() => this.field()?.nativeElement.select(), 100);
  }

  // chiffres et une seule virgule, 3 décimales au maximum
  type(event: Event): void {
    const field = event.target as HTMLInputElement;
    const [entier, ...reste] = field.value.replace(/\./g, ',').replace(/[^\d,]/g, '').split(',');
    field.value = entier.slice(0, 7) + (reste.length ? ',' + reste.join('').slice(0, 3) : '');
    this.text.set(field.value);
  }

  plus(n: number): void {
    const total = Math.min(9999999.999, (this.prix() ?? 0) + n);
    this.text.set(total.toFixed(3).replace('.', ','));
  }

  format(value: number): string {
    return value.toFixed(3).replace('.', ',') + ' DT';
  }

  confirm(): void {
    const prix = this.prix();
    if (prix !== null && this.ready() && !this.busy()) this.confirmed.emit(prix);
  }
}