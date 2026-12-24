import { Routes } from '@angular/router';
import { ResultsComponent } from './analysis/results.component';
import { UploadComponent } from './analysis/upload.component';
import { authGuard, guestGuard } from './auth/auth.guard';
import { LoginComponent } from './auth/login.component';
import { RegisterComponent } from './auth/register.component';

export const routes: Routes = [
  { path: 'login', component: LoginComponent, canActivate: [guestGuard] },
  { path: 'register', component: RegisterComponent, canActivate: [guestGuard] },
  { path: 'home', component: UploadComponent, canActivate: [authGuard] },
  { path: 'results/:id', component: ResultsComponent, canActivate: [authGuard] },
  { path: '', pathMatch: 'full', redirectTo: 'login' },
  { path: '**', redirectTo: 'login' }
];