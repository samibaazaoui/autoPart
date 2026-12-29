import { Component } from '@angular/core';
import { RouterLink, RouterLinkActive } from '@angular/router';

@Component({
  selector: 'app-page-nav',
  standalone: true,
  imports: [RouterLink, RouterLinkActive],
  template: `
    <nav aria-label="Navigation principale">
      <a routerLink="/home" routerLinkActive="on">Analyse</a>
      <a routerLink="/results" routerLinkActive="on">Mes pièces</a>
    </nav>
  `,
  styles: [`
    :host { display: flex; justify-content: center; padding: 14px 16px 0; }
    nav { display: inline-flex; gap: 4px; padding: 4px; background: #fff; border: 1px solid #eef1f6;
      border-radius: 12px; box-shadow: 0 6px 18px #14161a12; }
    a { padding: 8px 22px; border-radius: 9px; color: #5a6779; font-size: 14px; font-weight: 600;
      text-decoration: none; transition: background .2s, color .2s; }
    a:hover { background: #f2f5fb; color: #14161a; }
    a.on { background: linear-gradient(135deg, #1e3a8a, #1d4ed8); color: #fff; }
    a:focus-visible { outline: 3px solid #3b82f6; outline-offset: 2px; }
  `]
})
export class PageNavComponent {}