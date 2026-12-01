import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { GoogleSignInSdkLoader } from './api/google-sign-in-sdk';
import { routes } from './app.routes';
import type { GoogleSignInSdk } from './interfaces/google-sign-in';
import { AuthSession } from './auth/auth-session';

describe('Navegação do TicketWave', () => {
  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideRouter(routes), provideHttpClient(), provideHttpClientTesting()],
    });
  });

  it('abre o login em uma rota própria a partir da home', async () => {
    const harness = await RouterTestingHarness.create('/');
    const home = harness.routeNativeElement!;
    expect(home.querySelector('h1')?.textContent).toContain('O melhor acontece');

    home.querySelector<HTMLAnchorElement>('a[href="/entrar"]')!.click();
    await harness.fixture.whenStable();
    expect(TestBed.inject(Router).url).toBe('/entrar');
    expect(harness.routeNativeElement?.querySelector('h1')?.textContent).toContain('Entre na sua conta');
    expect(harness.routeNativeElement?.querySelector('dialog')).toBeNull();
  });

  it('após cadastro volta ao login com o e-mail preenchido', async () => {
    const harness = await RouterTestingHarness.create('/cadastro');
    const form = harness.routeNativeElement!.querySelector('form')!;
    const fields = {
      name: 'Pessoa Teste',
      phone: '11912345678',
      email: 'teste@example.test',
      birthDate: '1995-04-20',
      cpf: '529.982.247-25',
      password: 'senha-teste',
      passwordConfirmation: 'senha-teste',
    };
    for (const [name, value] of Object.entries(fields)) {
      (form.elements.namedItem(name) as HTMLInputElement).value = value;
    }
    const http = TestBed.inject(HttpTestingController);
    const input = (name: string) => form.elements.namedItem(name) as HTMLInputElement;
    const lookup = harness.routeNativeElement!.querySelector<HTMLButtonElement>('.zip-code button')!;
    const address = {
      zipCode: '01001-000',
      street: 'Praça da Sé',
      number: '12',
      complement: 'Sala 2',
      district: 'Sé',
      city: 'São Paulo',
      state: 'SP',
    };
    input('zipCode').value = '99999-999';
    lookup.click();
    http.expectOne('https://viacep.com.br/ws/99999999/json/').flush({ erro: true });
    await Promise.resolve();
    harness.detectChanges();
    expect(harness.routeNativeElement?.querySelector('#zip-code-status')?.textContent).toContain('CEP não encontrado');

    input('zipCode').value = address.zipCode;
    input('number').value = address.number;
    input('complement').value = address.complement;
    lookup.click();
    http.expectOne('https://viacep.com.br/ws/01001000/json/').flush({
      logradouro: address.street, bairro: address.district, localidade: address.city, uf: address.state,
      complemento: 'lado ímpar',
    });
    await Promise.resolve();
    for (const [name, value] of Object.entries(address)) {
      expect(input(name).value).toBe(value);
    }

    const confirmation = form.elements.namedItem('passwordConfirmation') as HTMLInputElement;
    confirmation.value = 'outra-senha';
    form.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
    http.expectNone('/v1/api/auth/register');
    harness.detectChanges();
    expect(harness.routeNativeElement?.querySelector('[role="alert"]')?.textContent).toContain('As senhas devem ser iguais.');

    confirmation.value = fields.passwordConfirmation;
    form.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
    const request = http.expectOne('/v1/api/auth/register');
    expect(request.request.body).toEqual({ ...fields, address });
    request.flush(null);

    await harness.fixture.whenStable();
    expect(TestBed.inject(Router).url).toBe('/entrar');
    expect(harness.routeNativeElement?.querySelector('[role="status"]')?.textContent).toContain('Conta criada');
    expect(harness.routeNativeElement?.querySelector<HTMLInputElement>('#email')?.value).toBe(fields.email);
    for (const challenge of http.match('/v1/api/auth/google/challenge')) {
      challenge.flush(null, { status: 204, statusText: 'No Content' });
    }
    http.verify();
  });

  it('cria, edita e exclui o perfil em Minha conta', async () => {
    const harness = await RouterTestingHarness.create('/entrar');
    const http = TestBed.inject(HttpTestingController);
    const login = TestBed.inject(AuthSession).login('teste@example.test', 'senha-teste');
    http.expectOne('/v1/api/auth/login').flush({ accessToken: 'access', refreshToken: 'refresh', expiresIn: 3600000 });
    await Promise.resolve();
    http.expectOne('/v1/api/auth/me').flush({ name: 'Pessoa Teste', email: 'teste@example.test', role: 'ROLE_CUSTOMER' });
    await login;

    const path = '/v1/api/profile/me';
    await harness.navigateByUrl('/conta');
    const view = harness.routeNativeElement!;
    http.expectOne({ url: path, method: 'GET' }).flush({}, { status: 404, statusText: 'Not Found' });
    await Promise.resolve();
    harness.detectChanges();

    const click = (label: string) => {
      Array.from(view.querySelectorAll('button')).find(button => button.textContent?.trim() === label)!.click();
      harness.detectChanges();
    };
    const submit = (name: string) => {
      const form = view.querySelector('form')!;
      (form.elements.namedItem('name') as HTMLInputElement).value = name;
      (form.elements.namedItem('interestList') as HTMLInputElement).value = 'Design, design, Música';
      form.querySelector<HTMLInputElement>('input[value="HIRE"]')!.checked = true;
      form.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
      const request = http.expectOne({ url: path, method: 'PUT' });
      expect(request.request.headers.get('Authorization')).toBe('Bearer access');
      expect(request.request.body.get('name')).toBe(name);
      expect(request.request.body.getAll('interests')).toEqual(['design', 'música']);
      expect(request.request.body.getAll('goals')).toEqual(['HIRE']);
      request.flush({
        name, occupation: 'Designer', city: 'São Paulo', bio: 'Gosto de shows.', photoType: null, photo: null,
        interests: ['design', 'música'], goals: ['HIRE'],
      });
    };

    click('Criar perfil');
    submit('Perfil da pessoa');
    await Promise.resolve();
    harness.detectChanges();
    http.expectOne(path + '/suggestions').flush([{
      userId: 'another-participant', name: 'Ana', occupation: null, city: null,
      sharedInterests: ['design'], matchedGoals: ['GET_HIRED'],
    }]);
    await Promise.resolve();
    harness.detectChanges();
    expect(view.textContent).toContain('Gosto de shows.');
    expect(view.querySelector('.suggestion-list')?.textContent).toContain('Ser contratado');
    click('Editar perfil');
    submit('Nome atualizado');
    await Promise.resolve();
    harness.detectChanges();
    http.expectOne(path + '/suggestions').flush([]);
    expect(view.textContent).toContain('Nome atualizado');

    click('Excluir perfil');
    http.expectNone({ url: path, method: 'DELETE' });
    click('Confirmar exclusão');
    http.expectOne({ url: path, method: 'DELETE' }).flush(null, { status: 204, statusText: 'No Content' });
    await Promise.resolve();
    harness.detectChanges();
    expect(view.textContent).toContain('Perfil excluído.');
    expect(view.textContent).toContain('Sair da conta');
    for (const challenge of http.match('/v1/api/auth/google/challenge')) {
      challenge.flush(null, { status: 204, statusText: 'No Content' });
    }
    http.verify();
  });

  it('solicita a recuperação e redefine a senha pelo token do link', async () => {
    const harness = await RouterTestingHarness.create('/entrar');
    const http = TestBed.inject(HttpTestingController);
    const router = TestBed.inject(Router);
    harness.routeNativeElement!.querySelector<HTMLAnchorElement>('a[href="/esqueci-minha-senha"]')!.click();
    await harness.fixture.whenStable();
    expect(router.url).toBe('/esqueci-minha-senha');

    let form = harness.routeNativeElement!.querySelector('form')!;
    (form.elements.namedItem('email') as HTMLInputElement).value = 'teste@example.test';
    form.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
    const request = http.expectOne('/v1/api/auth/forgot-password');
    expect(request.request.body).toEqual({ email: 'teste@example.test' });
    request.flush(null, { status: 202, statusText: 'Accepted' });
    await Promise.resolve();
    harness.detectChanges();
    expect(harness.routeNativeElement?.querySelector('[role="status"]')?.textContent).toContain('Se o e-mail estiver cadastrado');

    const token = 'a'.repeat(43);
    await harness.navigateByUrl('/redefinir-senha#' + token);
    form = harness.routeNativeElement!.querySelector('form')!;
    (form.elements.namedItem('password') as HTMLInputElement).value = 'nova-senha';
    const confirmation = form.elements.namedItem('passwordConfirmation') as HTMLInputElement;
    confirmation.value = 'senha-diferente';
    form.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
    http.expectNone('/v1/api/auth/reset-password');

    confirmation.value = 'nova-senha';
    form.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
    const reset = http.expectOne('/v1/api/auth/reset-password');
    expect(reset.request.body).toEqual({ token, password: 'nova-senha', passwordConfirmation: 'nova-senha' });
    reset.flush(null, { status: 204, statusText: 'No Content' });
    await harness.fixture.whenStable();
    expect(router.url).toBe('/entrar');
    expect(harness.routeNativeElement?.querySelector('[role="status"]')?.textContent).toContain('Senha atualizada');
    for (const challenge of http.match('/v1/api/auth/google/challenge')) {
      challenge.flush(null, { status: 204, statusText: 'No Content' });
    }
    http.verify();
  });

  it('vincula o Google e inicia a sessão da TicketWave', async () => {
    let receiveCredential!: Parameters<GoogleSignInSdk['initialize']>[0]['callback'];
    const sdk: GoogleSignInSdk = {
      initialize: options => {
        expect(options.client_id).toBe('test.apps.googleusercontent.com');
        expect(options.nonce).toBe('a'.repeat(43));
        receiveCredential = options.callback;
      },
      renderButton: container => { container.textContent = 'Entrar com Google'; },
    };
    vi.spyOn(TestBed.inject(GoogleSignInSdkLoader), 'load').mockResolvedValue(sdk);
    const harness = await RouterTestingHarness.create('/entrar');
    const http = TestBed.inject(HttpTestingController);
    const path = '/v1/api/auth/google';
    http.expectOne(path + '/challenge').flush({ clientId: 'test.apps.googleusercontent.com', nonce: 'a'.repeat(43) });
    await Promise.resolve();
    await Promise.resolve();
    harness.detectChanges();
    expect(harness.routeNativeElement?.textContent).toContain('Entrar com Google');

    receiveCredential({ credential: 'credential-from-google' });
    const first = http.expectOne(path);
    expect(first.request.body.credential).toBe('credential-from-google');
    first.flush({}, { status: 428, statusText: 'Precondition Required' });
    await Promise.resolve();
    await Promise.resolve();
    harness.detectChanges();

    const password = harness.routeNativeElement!.querySelector<HTMLInputElement>('#google-link-password')!;
    password.value = 'minha-senha';
    password.form!.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
    const confirmation = http.expectOne(path);
    expect(confirmation.request.body).toEqual({ credential: 'credential-from-google', password: 'minha-senha' });
    confirmation.flush({ accessToken: 'access', refreshToken: 'refresh', expiresIn: 3600000 });
    await Promise.resolve();
    const profile = http.expectOne('/v1/api/auth/me');
    expect(profile.request.headers.get('Authorization')).toBe('Bearer access');
    profile.flush({ name: 'Pessoa Teste', email: 'teste@example.test', role: 'ROLE_CUSTOMER' });
    await harness.fixture.whenStable();
    expect(TestBed.inject(Router).url).toBe('/');
    expect(TestBed.inject(AuthSession).user()?.name).toBe('Pessoa Teste');
    http.expectOne(request => request.url === '/v1/api/event').flush({ content: [], last: true });
    http.verify();
  });

  it('exibe o networking de cada classificação no detalhe do evento', async () => {
    const http = TestBed.inject(HttpTestingController);
    const session = TestBed.inject(AuthSession);
    const login = session.login('teste@example.test', 'minha-senha');
    http.expectOne('/v1/api/auth/login').flush({ accessToken: 'access', refreshToken: 'refresh', expiresIn: 3600000 });
    await Promise.resolve();
    http.expectOne('/v1/api/auth/me').flush({ name: 'Pessoa Teste', email: 'teste@example.test', role: 'ROLE_CUSTOMER' });
    await login;

    const harness = await RouterTestingHarness.create('/');
    const fixtures = [
      { id: 'pro', title: 'Encontro profissional', classification: 'PROFESSIONAL' },
      { id: 'social', title: 'Encontro social', classification: 'SOCIAL' },
    ];
    const catalog = http.expectOne(request => request.url === '/v1/api/event');
    expect(catalog.request.headers.get('Authorization')).toBe('Bearer access');
    catalog.flush({
      content: fixtures.map(event => ({
        ...event, category: 'Eventos', city: 'São Paulo', startDate: '2099-01-01T14:00:00',
        ticketPrice: 50, shortDescription: 'Descrição breve',
      })),
      last: true,
    });
    await Promise.resolve();
    harness.detectChanges();

    const home = harness.routeNativeElement!;
    const dialog = home.querySelector('dialog')!;
    dialog.showModal = () => dialog.setAttribute('open', '');
    const open = async (id: string, title: string, networkingFeatures: string[]) => {
      home.querySelector<HTMLButtonElement>(`button[aria-label="Ver detalhes de ${title}"]`)!.click();
      http.expectOne('/v1/api/event/' + id).flush({ description: 'Detalhes do encontro', networkingFeatures });
      await Promise.resolve();
      harness.detectChanges();
      return Array.from(dialog.querySelectorAll('.event-networking li'), item => item.textContent?.trim());
    };

    expect(await open('pro', 'Encontro profissional', ['MEETING_AGENDA', 'ROOMS']))
      .toEqual(['Agenda de reuniões', 'Salas']);
    expect(await open('social', 'Encontro social', ['WALL', 'GROUPS'])).toEqual(['Mural', 'Grupos']);
    expect(await open('social', 'Encontro social', [])).toEqual([]);
    http.verify();
  });

  it('abre a página pública do organizador sem login e navega pelos eventos', async () => {
    const harness = await RouterTestingHarness.create('/organizadores/agenda-litoral');
    const http = TestBed.inject(HttpTestingController);
    const profileUrl = '/v1/api/public/organizations/agenda-litoral';
    const request = http.expectOne(profileUrl + '?page=0');
    expect(request.request.headers.has('Authorization')).toBe(false);
    const profile = {
      slug: 'agenda-litoral', commercialName: 'Agenda Litoral', description: 'Encontros no litoral',
      logoUrl: 'https://assets.example.test/logo.png',
      events: {
        content: [{ slug: 'encontro', title: 'Encontro publicado', shortDescription: 'Resumo', startDate: '2099-01-01T10:00:00' }],
        pageNumber: 0, hasPrevious: false, hasNext: true,
      },
    };
    request.flush(profile);
    harness.detectChanges();
    const page = harness.routeNativeElement!;
    expect(page.querySelector('h1')?.textContent).toBe('Agenda Litoral');
    expect(page.querySelector('img')?.getAttribute('src')).toBe(profile.logoUrl);
    expect(page.textContent).toContain('Encontro publicado');

    await harness.navigateByUrl('/organizadores/agenda-litoral?pagina=1');
    http.expectOne(profileUrl + '?page=1').flush({
      ...profile, events: { content: [], pageNumber: 1, hasPrevious: true, hasNext: false },
    });
    harness.detectChanges();
    expect(page.textContent).toContain('Nenhum evento nesta página.');

    await harness.navigateByUrl('/organizadores/ausente?pagina=1');
    http.expectOne('/v1/api/public/organizations/ausente?page=1').flush(null, { status: 404, statusText: 'Not Found' });
    harness.detectChanges();
    expect(page.querySelector('h1')?.textContent).toBe('Página do organizador não encontrada');
    http.verify();
  });

  it('retoma o perfil comercial e as pendências da organização', async () => {
    const http = TestBed.inject(HttpTestingController);
    const session = TestBed.inject(AuthSession);
    const login = session.login('teste@example.test', 'minha-senha');
    http.expectOne('/v1/api/auth/login').flush({ accessToken: 'access', refreshToken: 'refresh', expiresIn: 3600000 });
    await Promise.resolve();
    http.expectOne('/v1/api/auth/me').flush({
      name: 'Pessoa Teste', email: 'teste@example.test', role: 'ROLE_CUSTOMER',
    });
    await login;

    const harness = await RouterTestingHarness.create('/organizador');
    const path = '/v1/api/organizations';
    const render = async () => {
      await Promise.resolve();
      harness.detectChanges();
    };
    http.expectOne(path).flush([]);
    await render();
    const page = harness.routeNativeElement!;
    const registration = page.querySelector('form')!;
    (registration.elements.namedItem('name') as HTMLInputElement).value = 'Eventos da Cidade';
    registration.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
    const create = http.expectOne(path);
    expect(create.request.headers.get('Authorization')).toBe('Bearer access');
    expect(create.request.body).toMatchObject({ name: 'Eventos da Cidade', type: 'PF' });
    create.flush({ id: 'organization-one' }, { status: 201, statusText: 'Created' });
    await render();

    const organization = {
      id: 'organization-one', name: 'Eventos da Cidade', type: 'PF',
      commercialName: null, contactEmail: null, description: null, financialStatus: 'PENDING',
      pending: ['COMMERCIAL_NAME', 'CONTACT_EMAIL', 'FINANCIAL_APPROVAL'],
      verificationStatus: 'PENDING', verificationReason: null, documentAvailable: false,
    };
    const ownerContext = { id: organization.id, name: organization.name, type: 'PF', commercialName: null, role: 'OWNER' };
    const collaboratorContext = { id: 'organization-two', name: 'Equipe convidada', type: 'PJ', commercialName: null, role: 'ADMIN' };
    const ownerPath = path + '/organization-one/context';
    const collaboratorPath = path + '/organization-two/context';
    http.expectOne(path).flush([ownerContext, collaboratorContext]);
    await render();
    http.expectOne(ownerPath).flush({ organization: ownerContext, onboarding: organization });
    await render();
    expect(page.textContent).toContain('Habilitação pendente');
    const profile = page.querySelector<HTMLInputElement>('#commercial-name')!.form!;
    (profile.elements.namedItem('commercialName') as HTMLInputElement).value = 'Agenda da Cidade';
    profile.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
    const update = http.expectOne(path + '/organization-one/commercial-profile');
    expect(update.request.body).toEqual({ commercialName: 'Agenda da Cidade', contactEmail: null, description: null });
    const saved = { ...organization, commercialName: 'Agenda da Cidade', pending: ['CONTACT_EMAIL', 'FINANCIAL_APPROVAL'] };
    update.flush(saved);
    await render();
    expect(page.textContent).toContain('Perfil comercial salvo');

    await harness.navigateByUrl('/esqueci-minha-senha');
    await harness.navigateByUrl('/organizador');
    const savedContext = { ...ownerContext, commercialName: saved.commercialName };
    http.expectOne(path).flush([savedContext, collaboratorContext]);
    await render();
    http.expectOne(ownerPath).flush({ organization: savedContext, onboarding: saved });
    await render();
    expect(harness.routeNativeElement!.querySelector<HTMLInputElement>('#commercial-name')!.value).toBe('Agenda da Cidade');
    expect(harness.routeNativeElement!.textContent).toContain('Informar o e-mail de contato');
    const verification = harness.routeNativeElement!.querySelector<HTMLButtonElement>(
      'section[aria-labelledby="verification-title"] button',
    )!;
    verification.form!.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
    http.expectOne(path + '/organization-one/verification/submit')
      .flush({ id: organization.id, status: 'IN_REVIEW', reason: null, documentAvailable: false });
    await render();
    expect(harness.routeNativeElement!.querySelector('section[aria-labelledby="verification-title"]')!.textContent)
      .toContain('Em análise');
    const publicForm = harness.routeNativeElement!.querySelector<HTMLInputElement>('#public-slug')!.form!;
    (publicForm.elements.namedItem('slug') as HTMLInputElement).value = 'agenda-da-cidade';
    (publicForm.elements.namedItem('logoUrl') as HTMLInputElement).value = 'https://assets.example.test/logo.png';
    publicForm.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
    const publish = http.expectOne(path + '/organization-one/public-profile');
    expect(publish.request.body).toEqual({ slug: 'agenda-da-cidade', logoUrl: 'https://assets.example.test/logo.png' });
    publish.flush({ ...saved, publicSlug: 'agenda-da-cidade', logoUrl: 'https://assets.example.test/logo.png' });
    await render();
    expect(harness.routeNativeElement!.querySelector('a[href="/organizadores/agenda-da-cidade"]')?.textContent)
      .toBe('Ver página pública');

    const organizer = harness.routeNativeElement!;
    organizer.querySelector<HTMLButtonElement>('app-organization-audit button')!.click();
    const audit = http.expectOne(path + '/organization-one/audit?page=0');
    expect(audit.request.headers.get('Authorization')).toBe('Bearer access');
    audit.flush({ content: [{
      id: 'audit-one', organizationId: 'organization-one', actorId: null, actorType: 'STRIPE',
      action: 'FINANCIAL_STATUS_CHANGED', resourceId: 'organization-one', occurredAt: '2026-12-01T00:00:00Z',
      result: 'SUCCESS', previousValue: 'PENDING', newValue: 'APPROVED',
    }], pageNumber: 0, hasPrevious: false, hasNext: false });
    await render();
    expect(organizer.querySelector('app-organization-audit')?.textContent).toContain('Status financeiro alterado');
    const choose = (index: number) => organizer.querySelectorAll<HTMLButtonElement>('.organization')[index].click();
    choose(1);
    const selection = http.expectOne(collaboratorPath);
    expect(selection.request.headers.get('Authorization')).toBe('Bearer access');
    selection.flush({ organization: collaboratorContext, onboarding: null });
    await render();
    expect(organizer.textContent).toContain('Organização ativa · Administrador');
    expect(organizer.querySelector('app-organization-audit')).toBeNull();
    expect(organizer.textContent).not.toContain('Gerar convite');
    expect(organizer.querySelector('#commercial-name')).toBeNull();

    choose(1);
    http.expectOne(collaboratorPath).flush({ message: 'Você não tem acesso a esta organização.' },
      { status: 403, statusText: 'Forbidden' });
    await render();
    http.expectOne(path).flush([savedContext]);
    await render();
    http.expectOne(ownerPath).flush({ organization: savedContext, onboarding: saved });
    await render();
    await render();
    expect(organizer.querySelector('[role="alert"]')?.textContent).toContain('Você não tem acesso');
    expect(organizer.querySelectorAll('.organization').length).toBe(1);
    expect(session.user()?.role).toBe('ROLE_CUSTOMER');
    http.verify();
  });

  it('preserva o convite durante o login e envia o aceite autenticado', async () => {
    const token = 'a'.repeat(43);
    const harness = await RouterTestingHarness.create('/convite#' + token);
    const http = TestBed.inject(HttpTestingController);
    const signIn = harness.routeNativeElement!.querySelector<HTMLAnchorElement>('a[href^="/entrar"]')!;
    signIn.click();
    await harness.fixture.whenStable();
    const form = harness.routeNativeElement!.querySelector('form')!;
    (form.elements.namedItem('email') as HTMLInputElement).value = 'teste@example.test';
    (form.elements.namedItem('password') as HTMLInputElement).value = 'minha-senha';
    form.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
    http.expectOne('/v1/api/auth/login').flush({ accessToken: 'access', refreshToken: 'refresh', expiresIn: 3600000 });
    await Promise.resolve();
    http.expectOne('/v1/api/auth/me').flush({ name: 'Pessoa Teste', email: 'teste@example.test', role: 'ROLE_CUSTOMER' });
    await harness.fixture.whenStable();
    expect(TestBed.inject(Router).url).toBe('/convite#' + token);
    harness.routeNativeElement!.querySelector('button')!.click();
    const request = http.expectOne('/v1/api/organizations/invitations/accept');
    expect(request.request.body).toEqual({ token });
    expect(request.request.headers.get('Authorization')).toBe('Bearer access');
    request.flush({ userId: 'member', name: 'Pessoa Teste', role: 'ADMIN', status: 'ACTIVE' });
    await Promise.resolve();
    harness.detectChanges();
    expect(harness.routeNativeElement!.querySelector('[role="status"]')?.textContent).toContain('Convite aceito');
    for (const challenge of http.match('/v1/api/auth/google/challenge')) {
      challenge.flush(null, { status: 204, statusText: 'No Content' });
    }
    http.verify();
  });
});
