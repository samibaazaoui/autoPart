import { Component, inject } from '@angular/core';
import { MatSnackBarRef } from '@angular/material/snack-bar';

@Component({
  selector: 'app-offline-snack',
  standalone: true,
  template: `
    <div class="icon" aria-hidden="true">
      <svg viewBox="0 0 24 24">
        <path d="M3 3l18 18M8.5 16.5a5 5 0 0 1 7 0M5 13a10 10 0 0 1 5.2-2.8M19 13a10 10 0 0 0-2-1.6M2 9a15 15 0 0 1 4.2-2.7M22 9a15 15 0 0 0-11-4M12 20h.01"/>
      </svg>
    </div>
    <div class="text">
      <strong>Pas de connexion Internet</strong>
      <span>Vos images sont conservées. Vérifiez le réseau.</span>
    </div>
    <button type="button" class="retry" (click)="ref.dismissWithAction()">Réessayer</button>
    <button type="button" class="close" aria-label="Fermer" (click)="ref.dismiss()">✕</button>
    <i class="timer" aria-hidden="true"></i>
  `,
  styles: [`
    :host { position: relative; display: flex; align-items: center; gap: 14px; overflow: hidden;
      padding: 14px 14px 17px; background: #fff; color: #14161a; border: 1px solid #f3d0cd;
      border-radius: 16px; box-shadow: 0 18px 45px #14161a2e;
      font-family: 'Barlow', 'Segoe UI', system-ui, sans-serif; }
    .icon { flex: none; display: grid; place-items: center; width: 44px; height: 44px; border-radius: 12px;
      background: #fdecea; color: #c4271b; animation: pulse 1.6s ease-in-out 3; }
    svg { width: 24px; height: 24px; fill: none; stroke: currentColor; stroke-width: 2;
      stroke-linecap: round; stroke-linejoin: round; }
    .text { flex: 1; display: grid; gap: 2px; min-width: 0; }
    strong { font-size: .98rem; }
    span { font-size: .85rem; color: #646a75; }
    button { flex: none; min-height: 36px; border: 0; border-radius: 9px; font: inherit; font-weight: 700; cursor: pointer; }
    button:focus-visible { outline: 3px solid #1d4ed8; outline-offset: 2px; }
    .retry { padding: 0 14px; background: #c4271b; color: #fff; }
    .retry:hover { background: #a61b14; }
    .close { width: 36px; background: transparent; color: #646a75; }
    .close:hover { background: #f1f3f6; }
    .timer { position: absolute; left: 0; bottom: 0; width: 100%; height: 3px; background: #c4271b;
      transform-origin: left; animation: countdown 4s linear forwards; }
    @keyframes countdown { to { transform: scaleX(0); } }
    @keyframes pulse { 50% { transform: scale(1.1); } }
    @media (max-width: 480px) { .icon { display: none; } }
    @media (prefers-reduced-motion: reduce) { .icon, .timer { animation: none; } }
    ::ng-deep .snack-offline .mat-mdc-snackbar-surface {
      padding: 0 !important; background: transparent !important; box-shadow: none !important; }
    ::ng-deep .snack-offline .mat-mdc-snack-bar-label { padding: 0 !important; }
    ::ng-deep .mat-mdc-snack-bar-container.snack-offline { margin-top: 20px; width: min(520px, 94vw); max-width: 94vw; }
  `]
})
export class OfflineSnackComponent {
  readonly ref = inject(MatSnackBarRef<OfflineSnackComponent>);
}