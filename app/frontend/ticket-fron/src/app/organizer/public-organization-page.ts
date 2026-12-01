import { HttpErrorResponse } from '@angular/common/http';
import { DatePipe } from '@angular/common';
import { Component, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { catchError, combineLatest, map, of, startWith, switchMap } from 'rxjs';
import { OrganizationApi } from '../api/organization-api';
import type { PublicOrganization } from '../interfaces/organization';

type PageState =
  | { status: 'loading' | 'missing' | 'error' }
  | { status: 'ready'; profile: PublicOrganization };

@Component({
  selector: 'app-public-organization-page',
  imports: [DatePipe, RouterLink],
  templateUrl: './public-organization-page.html',
  styleUrl: './public-organization-page.css',
})
export class PublicOrganizationPage {
  private readonly route = inject(ActivatedRoute);
  private readonly api = inject(OrganizationApi);

  protected readonly state = toSignal(combineLatest([this.route.paramMap, this.route.queryParamMap]).pipe(
    switchMap(([params, query]) => {
      const slug = params.get('slug')!;
      const page = Number(query.get('pagina'));
      return this.api.publicProfile(slug, Number.isSafeInteger(page) && page >= 0 && page <= 2147483647 ? page : 0).pipe(
        map((profile): PageState => ({ status: 'ready', profile })),
        catchError((error: unknown) => of<PageState>({
          status: error instanceof HttpErrorResponse && error.status === 404 ? 'missing' : 'error',
        })),
        startWith<PageState>({ status: 'loading' }),
      );
    }),
  ), { initialValue: { status: 'loading' } as PageState });
}
