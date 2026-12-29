import { HttpErrorResponse } from '@angular/common/http';
import { Component, ElementRef, OnDestroy, effect, inject, signal, viewChild } from '@angular/core';
import { MatSnackBar } from '@angular/material/snack-bar';
import { Router } from '@angular/router';
import { Subscription } from 'rxjs';
import { PageNavComponent } from './.page-nav.component';
import { AuthService } from '../auth/auth.service';
import { AnalysisService } from './analysis.service';
import { ProgressPanelComponent } from './progress-panel.component';
import { TopbarComponent } from './topbar.component';
import { loadImages, saveImages } from './image-store';
import { OfflineSnackComponent } from './offline-snack.component';

@Component({
  selector: 'app-upload',
  standalone: true,
  imports: [TopbarComponent, PageNavComponent, ProgressPanelComponent],
  template: `
    <app-topbar />
    <app-page-nav />
    <main>
      <h1>Analysez vos pièces</h1>
      <p class="sub">Une image par pièce. JPG, JPEG, PNG ou WebP, 5 Mo maximum.</p>

      <label class="drop" [class.over]="over()" [class.busy]="loading()"
             (dragover)="$event.preventDefault(); over.set(true)"
             (dragleave)="over.set(false)" (drop)="drop($event)">
        <input type="file" multiple accept="image/jpeg,image/png,image/webp"
               (change)="pick($event)" [disabled]="loading()">
        <svg viewBox="0 0 24 24" aria-hidden="true">
          <path d="M12 16V4m0 0L7 9m5-5 5 5M4 16v3a1 1 0 0 0 1 1h14a1 1 0 0 0 1-1v-3"/>
        </svg>
        <strong>{{ over() ? 'Déposez pour ajouter' : 'Glissez vos images ici' }}</strong>
        <span>ou cliquez pour parcourir</span>
      </label>

      @if (error()) { <div class="alert" role="alert">{{ error() }}</div> }
      @if (items().length) {
        <div class="toolbar">
          <span>{{ items().length }} image{{ items().length > 1 ? 's' : '' }} ajoutée{{ items().length > 1 ? 's' : '' }}</span>
          <button type="button" class="clear" (click)="clearAll()" [disabled]="loading()">
            <svg viewBox="0 0 24 24" aria-hidden="true">
              <path class="lid" d="M4 7h16M9 7V4h6v3"/>
              <path d="M6 7l1 13h10l1-13M10 11v5m4-5v5"/>
            </svg>
            Tout effacer
          </button>
        </div>
      }
      <div class="grid">
        @for (item of items(); track item.url) {
          <figure [class.scan]="loading()">
            <img [src]="item.url" [alt]="item.file.name">
            <button type="button" (click)="remove(item.url)" [disabled]="loading()"
                    aria-label="Retirer l’image">×</button>
            <figcaption [title]="item.file.name">{{ item.file.name }}</figcaption>
          </figure>
        }
      </div>

      @if (!stopped()) {
        <button class="primary go" type="button" (click)="analyze()"
                [disabled]="!items().length || loading()">
          @if (loading()) {
            <i class="spinner" aria-hidden="true"></i> Analyse en cours…
          } @else {
            Analyser
            @if (items().length) { {{ items().length }} image{{ items().length > 1 ? 's' : '' }} }
          }
        </button>
      }
      @if (loading() || stopped()) {
        <div #panel>
          <app-progress-panel [percent]="progress()" [stopped]="stopped()"
                              (cancel)="stopAnalysis()" (restart)="analyze()" />
        </div>
      }
    </main>
  `,
  styles: [`
    :host { --blue: #1652d9; --ink: #101c2e; --muted: #5a6779; --line: #dfe6f2;
      display: block; min-height: 100vh; background: #fff; color: var(--ink); }
    main { max-width: 820px; margin: 0 auto; padding: 48px 20px; }
    h1 { margin: 0 0 8px; font-size: clamp(1.7rem, 4vw, 2.3rem); letter-spacing: -.02em; }
    .sub { margin: 0 0 28px; color: var(--muted); line-height: 1.5; }
    .drop { position: relative; display: grid; justify-items: center; gap: 8px; margin: 0;
      padding: 48px 20px; border: 2px dashed #b9c8e4; border-radius: 20px; background: #fff;
      cursor: pointer; transition: border-color .2s, background .2s, transform .2s, box-shadow .2s; }
    .drop:hover, .drop:focus-within { border-color: var(--blue); box-shadow: 0 12px 32px #1652d91a; }
    .drop.over { border-style: solid; border-color: var(--blue); background: #eaf1ff; transform: scale(1.015); }
    .drop.busy { opacity: .55; pointer-events: none; }
    .drop input { position: absolute; opacity: 0; width: 1px; height: 1px; }
    .drop svg { width: 56px; height: 56px; padding: 14px; border-radius: 16px; background: #eaf1ff;
      fill: none; stroke: var(--blue); stroke-width: 2; stroke-linecap: round; stroke-linejoin: round;
      transition: transform .2s, background .2s, stroke .2s; }
    .drop:hover svg, .drop.over svg { transform: translateY(-4px); background: var(--blue); stroke: #fff; }
    .drop strong { font-size: 1.1rem; }
    .drop span { color: var(--muted); font-weight: 400; }
    .alert { margin-top: 16px; padding: 12px 16px; border: 1px solid #f5c2c0; border-radius: 12px;
      background: #fff1f0; color: #a61b14; }
    .grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(150px, 1fr)); gap: 16px; margin: 24px 0; }
    figure { position: relative; margin: 0; border: 1px solid var(--line); border-radius: 14px;
      overflow: hidden; background: #fff; animation: appear .25s ease-out;
      transition: box-shadow .2s, border-color .2s; }
    figure:hover { border-color: #9db6ee; box-shadow: 0 10px 24px #101c2e1f; }
    img { display: block; width: 100%; height: 130px; object-fit: cover; transition: transform .3s; }
    figure:hover img { transform: scale(1.05); }
    figcaption { position: relative; padding: 10px; background: #fff; font-size: .85rem;
      overflow: hidden; white-space: nowrap; text-overflow: ellipsis; }
    figure button { position: absolute; z-index: 1; top: 8px; right: 8px; width: 30px; height: 30px;
      border: 0; border-radius: 50%; background: #101c2ecc; color: #fff; font-size: 1.1rem;
      cursor: pointer; transition: background .2s, transform .2s; }
    figure button:hover:not(:disabled) { background: #d92d20; transform: scale(1.1); }
    figure button:disabled { opacity: 0; }
    figure button:focus-visible, .go:focus-visible { outline: 3px solid #7ea6ff; outline-offset: 2px; }
    figure.scan::after { content: ''; position: absolute; left: 0; right: 0; top: 0; height: 3px;
      background: var(--blue); box-shadow: 0 0 14px 4px #1652d980; animation: scan 1.6s ease-in-out infinite alternate; }
    .go { display: flex; align-items: center; justify-content: center; gap: 10px; width: 100%;
      min-height: 52px; border: 0; border-radius: 14px; background: var(--blue); color: #fff;
      font-size: 1.05rem; font-weight: 600; cursor: pointer; box-shadow: 0 8px 20px #1652d940;
      transition: background .2s, transform .15s, box-shadow .2s; }
    .go:hover:not(:disabled) { background: #0f43b8; transform: translateY(-2px); box-shadow: 0 12px 26px #1652d959; }
    .go:active:not(:disabled) { transform: translateY(0); }
    .go:disabled { background: #a9b6cf; box-shadow: none; cursor: not-allowed; }
    .spinner { width: 18px; height: 18px; border: 2px solid #ffffff66; border-top-color: #fff;
      border-radius: 50%; animation: spin .8s linear infinite; }
    .toolbar { display: flex; align-items: center; justify-content: space-between; gap: 12px;
      margin-top: 24px; color: var(--muted); font-size: .9rem; animation: appear .25s ease-out; }
    .toolbar + .grid { margin-top: 12px; }
    .clear { display: inline-flex; align-items: center; gap: 8px; min-height: 40px; padding: 0 16px;
      border: 1px solid #f5c2c0; border-radius: 999px; background: #fff; color: #d92d20;
      font-weight: 600; cursor: pointer;
      transition: background .2s, color .2s, border-color .2s, transform .15s, box-shadow .2s; }
    .clear svg { width: 18px; height: 18px; fill: none; stroke: currentColor; stroke-width: 2;
      stroke-linecap: round; stroke-linejoin: round; }
    .clear .lid { transform-box: fill-box; transform-origin: right bottom; transition: transform .2s; }
    .clear:hover:not(:disabled) { background: #d92d20; border-color: #d92d20; color: #fff;
      transform: translateY(-2px); box-shadow: 0 8px 18px #d92d2040; }
    .clear:hover:not(:disabled) .lid { transform: translateY(-2px) rotate(12deg); }
    .clear:active:not(:disabled) { transform: scale(.96); }
    .clear:focus-visible { outline: 3px solid #7ea6ff; outline-offset: 2px; }
    .clear:disabled { opacity: .45; cursor: not-allowed; }
    @keyframes appear { from { opacity: 0; transform: scale(.94); } }
    @keyframes scan { to { top: 127px; } }
    @keyframes spin { to { transform: rotate(360deg); } }
    @media (prefers-reduced-motion: reduce) {
      *, *::after { animation: none !important; transition: none !important; }
    }
  `]
})
export class UploadComponent implements OnDestroy {
  private api = inject(AnalysisService);
  private auth = inject(AuthService);
  private router = inject(Router);
  private snackBar = inject(MatSnackBar);

  items = signal<{ file: File; url: string }[]>([]);
  over = signal(false);
  loading = signal(false);
  stopped = signal(false);
  error = signal('');
  success = signal('');
  progress = signal(0);
  private ready = signal(false);
  private destroyed = false;
  private jobId = '';
  private uploadSub?: Subscription;
  private poll?: ReturnType<typeof setInterval>;
  private tick?: ReturnType<typeof setTimeout>;
  private redirect?: ReturnType<typeof setTimeout>;
  private panel = viewChild<ElementRef<HTMLElement>>('panel');

  constructor() {
    // S'exécute quand le panneau apparaît à l'écran
    effect(() => this.panel()?.nativeElement.scrollIntoView({
      behavior: matchMedia('(prefers-reduced-motion: reduce)').matches ? 'auto' : 'smooth',
      block: 'center'
    }));
    // Sauvegarde les images à chaque changement
    effect(() => {
      const files = this.items().map(i => i.file);
      if (this.ready()) saveImages(files).catch(() => {});
    });
    this.restore();
  }

  // Au retour sur la page : images, puis suivi de l'analyse
  private async restore(): Promise<void> {
    const files = await loadImages().catch(() => undefined);
    if (this.destroyed) return;
    if (files?.length) this.add(files);
    this.ready.set(true);

    const oldJob = sessionStorage.getItem('jobId');
    if (oldJob) this.analyze(oldJob);
  }

  pick(event: Event): void {
    const input = event.target as HTMLInputElement;
    this.add(Array.from(input.files ?? []));
    input.value = '';
  }

  drop(event: DragEvent): void {
    event.preventDefault();
    this.over.set(false);
    if (!this.loading()) this.add(Array.from(event.dataTransfer?.files ?? []));
  }

  private add(files: File[]): void {
    const ok = files.filter(f =>
      ['image/jpeg', 'image/png', 'image/webp'].includes(f.type) && f.size > 0 && f.size <= 5 * 1024 * 1024);
    this.error.set(ok.length < files.length ? 'Certaines images ont été ignorées (format ou taille).' : '');
    this.items.update(list => [...list, ...ok.map(file => ({ file, url: URL.createObjectURL(file) }))]);
  }

  remove(url: string): void {
    URL.revokeObjectURL(url);
    this.items.update(list => list.filter(i => i.url !== url));
    if (!this.items().length) this.stopped.set(false);
  }

  clearAll(): void {
    this.items().forEach(i => URL.revokeObjectURL(i.url));
    this.items.set([]);
    this.stopped.set(false);
    this.error.set('');
  }

  analyze(resumeId?: string): void {
    // hors ligne : on n'envoie rien, les images restent en place
    if (!resumeId && !navigator.onLine) {
      this.showOffline();
      return;
    }

    this.loading.set(true);
    this.stopped.set(false);
    this.error.set('');
    if (!resumeId) {
      sessionStorage.setItem('progress', '0');
      sessionStorage.setItem('startedAt', String(Date.now()));
    }
    // reprend à la dernière valeur affichée
    this.progress.set(Math.min(99, Number(sessionStorage.getItem('progress') ?? 0)));

    let target = 0;                  // avancement réel envoyé par le backend
    let analysisId: string | null = null;

    // Avance toujours de 1 ; seule la vitesse change
    const count = () => {
      const p = this.progress();

      if (p === 100) {
        sessionStorage.removeItem('jobId');
        this.redirect = setTimeout(() => {
          this.clearAll();            // retire les images
          this.loading.set(false);    // masque la progression et réactive la page
          this.success.set('Analyse terminée. Les pièces sont dans « Mes pièces ».');
        }, 1200);
        return;
      }
      // Reste sous 90 % (arrêt possible) tant que le backend n'enregistre pas
      if (analysisId || p < (target >= 90 ? 99 : 89)) this.progress.set(p + 1);

      const next = this.progress();
      sessionStorage.setItem('progress', String(next));
      const delay = analysisId ? 20
        : next < target ? 60
        : next < 50 ? 200
        : next < 80 ? 400
        : next < 95 ? 800
        : 2000;
      this.tick = setTimeout(count, delay);
    };
    count();

    const jobId = this.jobId = resumeId ?? crypto.randomUUID();
    sessionStorage.setItem('jobId', jobId);

    let misses = 0;
    this.poll = setInterval(() => this.api.progress(jobId).subscribe({
      next: r => {
        if (jobId !== this.jobId || this.destroyed) return;
        target = r.percent;
        if (r.status === 'DONE') {
          analysisId = r.analysisId;
          clearInterval(this.poll);
        } else if (r.status === 'CANCELLED') {
          this.showStopped();
        } else if (r.status === 'FAILED') {
          this.showFailed();
        } else if (r.status === 'UNKNOWN' && resumeId && ++misses >= 15) {
          this.showFailed(); // le backend n'a jamais reçu les images
        }
      },
      error: () => {}
    }), 2000);

    if (resumeId) return; // reprise : ne pas renvoyer les images

    // null remplace l'année tant que AnalysisService attend ce paramètre
    this.uploadSub = this.api.upload(this.items().map(i => i.file), null, jobId).subscribe({
      next: res => {
        clearInterval(this.poll);
        analysisId = res.analysisId;
      },
      error: (e: HttpErrorResponse) => {
        if (this.destroyed) return;
        if (e.status === 0) {
          // coupure pendant l'envoi ; sinon page rechargée : le suivi reprendra
          if (!navigator.onLine) this.showFailed();
          return;
        }
        if (e.status === 503) { // le serveur n'a pas accès à Internet
          this.stopTimers();
          sessionStorage.removeItem('jobId');
          this.loading.set(false);
          this.showOffline();
          return;
        }
        if (e.status === 409) {
          this.showStopped();
          return;
        }
        if (e.status === 401 || e.status === 403) {
          this.stopTimers();
          sessionStorage.removeItem('jobId');
          this.auth.logout();
          this.router.navigate(['/login']);
          return;
        }
        this.showFailed();
      }
    });
  }

  stopAnalysis(): void {
    const jobId = this.jobId;
    this.api.cancel(jobId).subscribe({
      next: () => {
        if (jobId === this.jobId) this.showStopped();
      },
      error: (e: HttpErrorResponse) => {
        // 409 : déjà en cours d'enregistrement, on laisse terminer
        if (e.status !== 409) this.error.set('Impossible d’arrêter l’analyse. Réessayez.');
      }
    });
  }

  private showOffline(): void {
    this.snackBar.openFromComponent(OfflineSnackComponent, {
      duration: 4000,
      verticalPosition: 'top',
      horizontalPosition: 'center',
      politeness: 'assertive',
      panelClass: 'snack-offline'
    }).onAction().subscribe(() => this.analyze());
  }

  private showStopped(): void {
    this.uploadSub?.unsubscribe();
    this.stopTimers();
    sessionStorage.removeItem('jobId');
    this.loading.set(false);
    this.stopped.set(true);
  }

  private showFailed(): void {
    this.stopTimers();
    sessionStorage.removeItem('jobId');
    this.loading.set(false);
    if (!navigator.onLine) this.showOffline();
    else this.error.set('L’analyse a échoué. Vérifiez le backend et réessayez.');
  }

  private stopTimers(): void {
    clearInterval(this.poll);
    clearTimeout(this.tick);
  }

  ngOnDestroy(): void {
    this.destroyed = true;
    this.stopTimers();
    clearTimeout(this.redirect);
    this.items().forEach(i => URL.revokeObjectURL(i.url));
  }
}