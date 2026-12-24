import { Component } from '@angular/core';
import { RouterLink } from '@angular/router';

@Component({
  selector: 'app-logo',
  standalone: true,
  imports: [RouterLink],
  template: `
    <a routerLink="/" aria-label="AutoPart Intelligence, accueil">
      <svg viewBox="0 0 64 64" aria-hidden="true">
        <rect width="64" height="64" rx="16" class="bg"/>
        <path class="frame" d="M11 21V11h10M43 11h10v10M53 43v10H43M21 53H11V43"/>
        <g class="nut">
          <path d="M32 17l13 7.5v15L32 47l-13-7.5v-15z"/>
          <circle cx="32" cy="32" r="6.5"/>
        </g>
        <circle cx="49" cy="15" r="5" class="signal"/>
      </svg>
      <span class="name">
        <strong>Auto<em>Part</em></strong>
        <span>Intelligence</span>
      </span>
    </a>
  `,
  styles: [`
    a { display: inline-flex; align-items: center; gap: 12px; color: #101c2e; text-decoration: none; }
    svg { width: 46px; height: 46px; filter: drop-shadow(0 6px 10px #1652d940); }
    .bg { fill: #1652d9; }
    .frame { fill: none; stroke: #fff; stroke-width: 3.5; stroke-linecap: round; stroke-linejoin: round;
      transform-origin: 32px 32px; transition: transform .25s; }
    .nut { transform-origin: 32px 32px; transition: transform .6s; }
    .nut path { fill: #fff; }
    .nut circle { fill: #1652d9; }
    .signal { fill: #f97316; stroke: #fff; stroke-width: 2.5; animation: blink 2s ease-in-out infinite; }
    a:hover .nut { transform: rotate(60deg); }
    a:hover .frame { transform: scale(1.06); }

    .name { display: flex; flex-direction: column; line-height: 1; }
    strong { font-size: 1.45rem; font-weight: 700; letter-spacing: -.01em; }
    em { font-style: normal; color: #1652d9; }
    .name > span { margin-top: 4px; font-size: .68rem; font-weight: 600; color: #5a6779;
      text-transform: uppercase; letter-spacing: .3em; }

    @keyframes blink { 50% { opacity: .45; } }
    @media (prefers-reduced-motion: reduce) { .signal { animation: none; } .nut, .frame { transition: none; } }
  `]
})
export class LogoComponent {}