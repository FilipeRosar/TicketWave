export function redirectToStripe(url: string, host: 'checkout.stripe.com' | 'connect.stripe.com'): void {
  const target = new URL(url);
  if (target.origin !== 'https://' + host) throw new Error('Endereço Stripe inválido.');
  window.location.assign(target.href);
}
