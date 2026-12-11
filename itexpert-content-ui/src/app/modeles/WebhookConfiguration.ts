export interface WebhookConfiguration {
  name: string;
  url: string;
  secret: string;
  method: string;
  appName: string;
  watchData: boolean;
}
