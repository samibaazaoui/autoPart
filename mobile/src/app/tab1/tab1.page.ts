import { HttpClient, type HttpErrorResponse } from '@angular/common/http';
import { Component, type OnDestroy, computed, inject, signal } from '@angular/core';
import { Camera, MediaTypeSelection } from '@capacitor/camera';
import { Haptics, ImpactStyle, NotificationType } from '@capacitor/haptics';
import {
  IonButton, IonContent, IonFooter, IonHeader, IonIcon, IonRippleEffect, IonToolbar, NavController
} from '@ionic/angular';
import { addIcons } from 'ionicons';
import {
  camera, checkmark, close, images, scanOutline, sunnyOutline, textOutline, trashOutline
} from 'ionicons/icons';
import type { Subscription } from 'rxjs';

import { API_URL, AuthService } from '../auth/auth';
import { VerificationService } from '../auth/verification';

const MAX_PHOTOS = 1000;
const MAX_SIZE = 5 * 1024 * 1024;
const TYPES = ['image/jpeg', 'image/png', 'image/webp'];
const PHOTO_OPTIONS = { quality: 80, targetWidth: 1600, targetHeight: 1600 };

// crypto.randomUUID est indisponible en HTTP sur une adresse IP
const uuid = () => '10000000-1000-4000-8000-100000000000'.replace(/[018]/g,
  c => (+c ^ crypto.getRandomValues(new Uint8Array(1))[0] & 15 >> +c / 4).toString(16));

@Component({
  selector: 'app-tab1',
  imports: [IonButton, IonContent, IonFooter, IonHeader, IonIcon, IonRippleEffect, IonToolbar],
  templateUrl: './tab1.page.html',
  styleUrl: './tab1.page.scss'
})
export class Tab1Page implements OnDestroy {
  private readonly http = inject(HttpClient);
  private readonly auth = inject(AuthService);
  private readonly nav = inject(NavController);
  private readonly verification = inject(VerificationService);
  private checking = false;

  readonly steps = [
    { name: 'Envoi', end: 5 },
    { name: 'Recherche visuelle', end: 47 },
    { name: 'Analyse IA', end: 90 },
    { name: 'Enregistrement', end: 101 }
  ];
  readonly tips = [
    { icon: 'scan-outline', text: 'Cadrez la pièce entière, sur un fond uni.' },
    { icon: 'sunny-outline', text: 'Utilisez une bonne lumière, sans reflets.' },
    { icon: 'text-outline', text: 'Montrez la référence si elle est visible.' }
  ];

  readonly photos = signal<string[]>([]);
  readonly loading = signal(false);
  readonly percent = signal(0);
  readonly message = signal('');
  readonly done = signal(false);
  readonly tip = signal(0);
  readonly confirming = signal(false);
  readonly full = computed(() => this.photos().length >= MAX_PHOTOS);
  readonly current = computed(() => this.steps.findIndex(s => this.percent() < s.end));

  private audio?: AudioContext;
  private jobId = '';
  private upload?: Subscription;
  private poll?: ReturnType<typeof setInterval>;
  private tick?: ReturnType<typeof setTimeout>;
  private messageTimer?: ReturnType<typeof setTimeout>;
  private confirmTimer?: ReturnType<typeof setTimeout>;
  private target = 0;      // avancement réel envoyé par le backend
  private saved = false;   // le backend a terminé
  private readonly rotation = setInterval(() => this.tip.update(i => (i + 1) % this.tips.length), 3500);

  constructor() {
    addIcons({ camera, checkmark, close, images, scanOutline, sunnyOutline, textOutline, trashOutline });
  }

  async take(): Promise<void> {
    if (this.full()) return;
    this.vibrate();
    try {
      const photo = await Camera.takePhoto(PHOTO_OPTIONS);
      this.addPhotos([photo.webPath]);
    } catch { /* annulé par l'utilisateur */ }
  }

  async pick(): Promise<void> {
    if (this.full()) return;
    this.vibrate();
    try {
      const { results } = await Camera.chooseFromGallery({
        ...PHOTO_OPTIONS,
        mediaType: MediaTypeSelection.Photo,
        allowMultipleSelection: true,
        limit: MAX_PHOTOS - this.photos().length
      });
      this.addPhotos(results.map(r => r.webPath));
    } catch { /* annulé par l'utilisateur */ }
  }

  remove(path: string): void {
    this.photos.update(list => list.filter(p => p !== path));
  }

  // 1er toucher : demande confirmation ; 2e toucher : efface
  clearAll(): void {
    this.vibrate();
    clearTimeout(this.confirmTimer);
    if (!this.confirming()) {
      this.confirming.set(true);
      this.confirmTimer = setTimeout(() => this.confirming.set(false), 3000);
      return;
    }
    this.confirming.set(false);
    this.photos.set([]);
    this.message.set('');
  }

  async analyze(): Promise<void> {
    this.vibrate(ImpactStyle.Medium);   // vibration au clic sur « Analyser »
    this.unlockSound();                 // Safari exige un toucher pour autoriser le son

    if (!navigator.onLine) {
      this.message.set('Pas de connexion Internet.');
      return;
    }

    // compte non vérifié : un message s'affiche et les photos restent
    if (this.checking) return;
    this.checking = true;
    const allowed = await this.verification.canAnalyze();
    this.checking = false;
    if (!allowed) return;

    this.loading.set(true);
    this.percent.set(0);
    this.message.set('');

    const data = new FormData();
    try {
      for (const [i, path] of this.photos().entries()) {
        const blob = await (await fetch(path)).blob();
        if (!TYPES.includes(blob.type) || blob.size > MAX_SIZE) {
          return this.finish('Une image est trop grande ou son format n’est pas accepté.');
        }
        data.append('files', blob, `piece-${i + 1}.${blob.type.split('/')[1]}`);
      }
    } catch {
      return this.finish('Impossible de lire une image.');
    }

    this.jobId = uuid();
    data.append('jobId', this.jobId);
    this.target = 0;
    this.saved = false;
    this.startCounter();
    this.poll = setInterval(() => this.refreshProgress(this.jobId), 2000);

    this.upload = this.http.post(`${API_URL}/analyses/upload`, data).subscribe({
      next: () => {
        clearInterval(this.poll);
        this.saved = true;   // le compteur file jusqu'à 100 %
      },
      error: (e: HttpErrorResponse) => this.fail(e)
    });
  }

  cancel(): void {
    this.http.post(`${API_URL}/analyses/cancel/${this.jobId}`, {}).subscribe({
      next: () => {
        this.upload?.unsubscribe();
        this.finish('Analyse arrêtée.');
      },
      error: (e: HttpErrorResponse) => {
        // 409 : déjà en cours d'enregistrement, on laisse terminer
        if (e.status !== 409) this.message.set('Impossible d’arrêter l’analyse.');
      }
    });
  }

  seeParts(): void {
    this.done.set(false);
    this.nav.navigateRoot('/tabs/tab2');
  }

  ngOnDestroy(): void {
    clearInterval(this.poll);
    clearInterval(this.rotation);
    clearTimeout(this.tick);
    clearTimeout(this.messageTimer);
    clearTimeout(this.confirmTimer);
    void this.audio?.close();
  }

  // Avance toujours de 1 ; seule la vitesse change
  private startCounter(): void {
    const count = () => {
      if (this.percent() >= 100) {
        this.tick = setTimeout(() => {
          this.finish();
          this.photos.set([]);
          this.done.set(true);
          this.vibrateSuccess();   // vibration de réussite (application native)
          this.playSuccess();      // son de réussite
        }, 600);
        return;
      }
      // reste sous 90 % (arrêt possible) tant que le backend n'enregistre pas
      if (this.saved || this.percent() < (this.target >= 90 ? 99 : 89)) {
        this.percent.update(p => p + 1);
      }
      const p = this.percent();
      const delay = this.saved ? 20
        : p < this.target ? 60
        : p < 50 ? 200
        : p < 80 ? 400
        : p < 95 ? 800
        : 2000;
      this.tick = setTimeout(count, delay);
    };
    count();
  }

  private vibrate(style = ImpactStyle.Light): void {
    void Haptics.impact({ style }).catch(() => {});
  }

  private vibrateSuccess(): void {
    void Haptics.notification({ type: NotificationType.Success }).catch(() => {});
  }

  private unlockSound(): void {
    try {
      this.audio ??= new AudioContext();
      void this.audio.resume().catch(() => {});
    } catch { /* son non disponible */ }
  }

  // Deux notes montantes, courtes et douces
  private playSuccess(): void {
    const audio = this.audio;
    if (!audio) return;
    [880, 1318.5].forEach((frequency, i) => {
      const start = audio.currentTime + i * 0.12;
      const oscillator = audio.createOscillator();
      const volume = audio.createGain();
      oscillator.frequency.value = frequency;
      volume.gain.setValueAtTime(0.0001, start);
      volume.gain.exponentialRampToValueAtTime(0.2, start + 0.02);
      volume.gain.exponentialRampToValueAtTime(0.0001, start + 0.35);
      oscillator.connect(volume).connect(audio.destination);
      oscillator.start(start);
      oscillator.stop(start + 0.4);
    });
  }

  private addPhotos(paths: (string | undefined)[]): void {
    const valid = paths.filter((p): p is string => !!p);
    this.photos.update(list => [...list, ...valid].slice(0, MAX_PHOTOS));
    this.message.set('');
    this.done.set(false);
    this.confirming.set(false);
  }

  private refreshProgress(jobId: string): void {
    this.http.get<{ percent: number }>(`${API_URL}/analyses/progress/${jobId}`).subscribe({
      next: r => {
        if (jobId === this.jobId && this.loading()) this.target = r.percent;
      },
      error: () => {}
    });
  }

  private fail(e: HttpErrorResponse): void {
    if (e.status === 423) {
      this.finish();
      void this.verification.warn();
      return;
    }
    if (e.status === 401 || e.status === 403) {
      this.finish();
      this.auth.logout();
      this.nav.navigateRoot('/login');
      return;
    }
    this.finish(e.status === 409 ? 'Analyse arrêtée.'
      : e.status === 503 ? 'Le serveur n’a pas accès à Internet.'
      : 'L’analyse a échoué.');
  }

  private finish(message = ''): void {
    clearInterval(this.poll);
    clearTimeout(this.tick);
    this.loading.set(false);
    this.message.set(message);
    clearTimeout(this.messageTimer);
    if (message) this.messageTimer = setTimeout(() => this.message.set(''), 2000);
  }
}