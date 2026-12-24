import {
  Component, DestroyRef, ElementRef, computed, effect, inject, input, output, signal, viewChild
} from '@angular/core';

@Component({
  selector: 'app-progress-panel',
  standalone: true,
  template: `
    <section class="panel" [attr.data-state]="state()" (keydown.escape)="confirming.set(false)">
      <header>
        <div>
          <strong aria-live="polite">{{ title() }}</strong>
          <p>{{ detail() }}</p>
        </div>
        <span class="value">{{ value() }}&nbsp;%</span>
      </header>

      <div class="track" role="progressbar" aria-label="Progression de l’analyse"
           aria-valuemin="0" aria-valuemax="100" [attr.aria-valuenow]="value()">
        <span [style.width.%]="value()"></span>
      </div>

      <ol>
        @for (s of steps; track s.name) {
          <li [class.ok]="value() >= s.end" [class.now]="$index === current()"
              [attr.aria-current]="$index === current() ? 'step' : null">
            <i aria-hidden="true">{{ value() >= s.end ? '✓' : $index + 1 }}</i>{{ s.name }}
          </li>
        }
      </ol>

      <footer>
        <span class="time">Temps écoulé : {{ clock() }}</span>

        @if (state() === 'running') {
          @if (confirming() && canStop()) {
            <div class="confirm" role="group" aria-label="Confirmer l’arrêt">
              <span>La progression sera perdue.</span>
              <button #keep type="button" (click)="confirming.set(false)">Continuer</button>
              <button type="button" class="danger" (click)="stop()">Oui, arrêter</button>
            </div>
          } @else {
            <button type="button" class="stop" [disabled]="!canStop()" (click)="confirming.set(true)">
              <b aria-hidden="true"></b>Arrêter l’analyse
            </button>
          }
        } @else if (state() === 'stopped') {
          <button type="button" class="primary" (click)="relaunch()">Relancer l’analyse</button>
        }
      </footer>
    </section>
  `,
  styles: [`
    .panel { --accent: #1652d9; --ink: #101c2e; --muted: #5d6b80; --line: #e3e9f3;
      container-type: inline-size; margin-top: 20px; padding: 24px; color: var(--ink);
      background: #fff; border: 1px solid var(--line); border-radius: 16px; }
    .panel[data-state=done] { --accent: #12803c; }
    .panel[data-state=stopped] { --accent: #a15c00; }
    header, footer { display: flex; justify-content: space-between; align-items: center;
      flex-wrap: wrap; gap: 12px; }
    strong { font-size: 1.1rem; }
    p { margin: 4px 0 0; color: var(--muted); font-size: .9rem; }
    .value { font-size: 2.25rem; font-weight: 700; color: var(--accent); font-variant-numeric: tabular-nums; }
    .track { height: 10px; margin: 16px 0 20px; overflow: hidden; background: #edf1f8; border-radius: 99px; }
    .track span { display: block; height: 100%; background: var(--accent); border-radius: 99px;
      transition: width .6s ease; }
    [data-state=running] .track span {
      background: repeating-linear-gradient(45deg, #1652d9 0 12px, #3b76f0 12px 24px) 0 0 / 34px 34px;
      animation: slide .8s linear infinite; }
    ol { display: grid; grid-template-columns: repeat(4, 1fr); gap: 8px; margin: 0 0 20px; padding: 0;
      list-style: none; }
    li { display: grid; justify-items: center; align-content: start; gap: 6px; text-align: center;
      font-size: .85rem; color: var(--muted); }
    i { display: grid; place-items: center; width: 30px; height: 30px; font-style: normal; font-weight: 700;
      border: 2px solid var(--line); border-radius: 50%; transition: background .3s; }
    .now, .ok { color: var(--ink); }
    .now { font-weight: 600; }
    .now i { border-color: var(--accent); color: var(--accent); }
    [data-state=running] .now i { animation: pulse 1.2s infinite; }
    .ok i { background: var(--accent); border-color: var(--accent); color: #fff; }
    footer { padding-top: 16px; border-top: 1px solid var(--line); }
    .time { color: var(--muted); font-size: .85rem; font-variant-numeric: tabular-nums; }
    .confirm { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; font-size: .9rem; }
    button { display: inline-flex; align-items: center; gap: 8px; min-height: 40px; padding: 0 16px;
      font: inherit; font-weight: 600; color: var(--ink); background: #fff; cursor: pointer;
      border: 1px solid #cdd6e4; border-radius: 10px; transition: background .2s, border-color .2s; }
    button:focus-visible { outline: 3px solid #3b76f0; outline-offset: 2px; }
    button:disabled { opacity: .5; cursor: not-allowed; }
    .stop { color: #b42318; border-color: #f3c5c1; }
    .stop:hover:not(:disabled) { background: #fef3f2; border-color: #b42318; }
    .stop b { width: 10px; height: 10px; background: currentColor; border-radius: 2px; }
    .danger { background: #b42318; border-color: #b42318; color: #fff; }
    .primary { background: #1652d9; border-color: #1652d9; color: #fff; }
    @container (max-width: 420px) { ol { grid-template-columns: repeat(2, 1fr); } }
    @keyframes slide { to { background-position: 34px 0; } }
    @keyframes pulse { from { box-shadow: 0 0 0 0 #1652d955; } to { box-shadow: 0 0 0 9px #1652d900; } }
    @media (prefers-reduced-motion: reduce) { * { animation: none !important; transition: none !important; } }
  `]
})
export class ProgressPanelComponent {
  percent = input.required<number>();
  stopped = input(false);
  cancel = output<void>();
  restart = output<void>();

  readonly steps = [
    { name: 'Envoi', start: 0, end: 5 },
    { name: 'Recherche visuelle', start: 5, end: 47 },
    { name: 'Analyse IA', start: 47, end: 90 },
    { name: 'Enregistrement', start: 90, end: 100 }
  ];

  confirming = signal(false);
  private elapsed = signal(Math.floor(
   (Date.now() - Number(sessionStorage.getItem('startedAt') ?? Date.now())) / 1000));  private keepButton = viewChild<ElementRef<HTMLButtonElement>>('keep');

  value = computed(() => Math.round(Math.min(100, Math.max(0, this.percent()))));
  state = computed(() =>
    this.value() === 100 ? 'done' : this.stopped() ? 'stopped' : 'running');
  current = computed(() => this.steps.findIndex(s => this.value() < s.end));
  // Pendant l’enregistrement, il est trop tard pour annuler proprement
  canStop = computed(() => this.value() < 90);

  title = computed(() => {
    if (this.state() === 'done') return 'Analyse terminée';
    if (this.state() === 'stopped') return 'Analyse arrêtée';
    return this.steps[this.current()].name + '…';
  });

  detail = computed(() => {
    if (this.state() === 'done') return 'Les résultats sont enregistrés.';
    if (this.state() === 'stopped') return `Interrompue à ${this.value()} %.`;
    if (!this.canStop()) return 'Finalisation : l’arrêt n’est plus possible.';
    const t = this.elapsed(), p = this.value();
    if (t < 3 || p < 10) return 'Veuillez garder cette page ouverte.';
    return `Environ ${Math.ceil(t * (100 - p) / p)} s restantes`;
  });

  clock = computed(() => {
    const t = this.elapsed();
    return `${Math.floor(t / 60)}:${String(t % 60).padStart(2, '0')}`;
  });

  constructor() {
    const timer = setInterval(() => {
      if (this.state() === 'running') this.elapsed.update(t => t + 1);
    }, 1000);
    inject(DestroyRef).onDestroy(() => clearInterval(timer));
    // Place le focus sur le choix sans risque
    effect(() => this.keepButton()?.nativeElement.focus());
  }

  stop() {
    this.confirming.set(false);
    this.cancel.emit();
  }

  relaunch() {
    this.elapsed.set(0);
    this.restart.emit();
  }
}