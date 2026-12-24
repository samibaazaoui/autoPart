import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, tap } from 'rxjs';
import { API_URL } from '../auth/auth.service';

export interface Candidate { selected: boolean; yearStart: number | null; yearEnd: number | null; }
export interface PartResult {
  success: boolean;
  name: string | null; brand: string | null; model: string | null; description: string | null;
  confidence: number | null;
  selectedLensResult: { title: string; source: string; link: string } | null;
  candidates: Candidate[] | null;
  warnings: string[] | null;
  fallbackUsed: boolean;
  decision: string | null;
}
export interface Analysis {
  analysisId: string;
  status: string;
  result: { total: number; succeeded: number; failed: number; items: { index: number; result: PartResult }[] };
}

@Injectable({ providedIn: 'root' })
export class AnalysisService {
  private http = inject(HttpClient);

  // Dernière analyse et ses images (gardées tant que la page n'est pas rechargée)
  last: Analysis | null = null;
  previews: string[] = [];
  previewsId: string | null = null;

  upload(files: File[], vehicleYear: number | null, jobId: string): Observable<Analysis> {
    const data = new FormData();
    files.forEach(f => data.append('files', f));
    if (vehicleYear) data.append('vehicleYear', String(vehicleYear));

    data.append('jobId', jobId);

    return this.http.post<Analysis>(`${API_URL}/analyses/upload`, data).pipe(
      tap(res => {
        this.previews.forEach(URL.revokeObjectURL);
        this.previews = files.map(f => URL.createObjectURL(f));
        this.last = res;
      })
    );
  }

 progress(jobId: string): Observable<{ percent: number; status: string; analysisId: string | null }> {
  return this.http.get<{ percent: number; status: string; analysisId: string | null }>(
    `${API_URL}/analyses/progress/${jobId}`);
}

  get(id: string): Observable<Analysis> {
    return this.http.get<Analysis>(`${API_URL}/analyses/${id}`);
  }
  cancel(jobId: string): Observable<void> {
  return this.http.post<void>(`${API_URL}/analyses/cancel/${jobId}`, {});
}
}