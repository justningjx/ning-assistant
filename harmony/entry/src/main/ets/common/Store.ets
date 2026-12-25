import { preferences } from '@kit.ArkData';
import { common } from '@kit.AbilityKit';

/**
 * 本地存储：配置/记忆/笔记/会话存应用沙箱 preferences，只存本机、不上传。
 * 说明：API Key 目前与配置同存 preferences（应用私有沙箱，其它应用读不到）；
 * 后续可迁移到 Asset Store Kit（@kit.AssetStoreKit）做硬件级加密存储，接口已隔离在此文件。
 */
export class Store {
  private pref: preferences.Preferences | null = null;
  async init(context: common.UIAbilityContext): Promise<void> {
    this.pref = await preferences.getPreferences(context, 'xiaobai');
  }
  getString(key: string, fallback: string): string {
    if (!this.pref) { return fallback; }
    const v: preferences.ValueType = this.pref.getSync(key, fallback);
    return typeof v === 'string' ? v as string : fallback;
  }
  async putString(key: string, value: string): Promise<void> {
    if (!this.pref) { return; }
    await this.pref.put(key, value);
    await this.pref.flush();
  }
  // 选择即保存：服务商/模型/Key 改动立刻落盘（防安卓 v0.4.6 那种选择丢失）
  providerId(): string { return this.getString('provider', 'zhipu'); }
  model(): string { return this.getString('model', 'glm-4.7-flash'); }
  apiKey(providerId: string): string { return this.getString(`key_${providerId}`, ''); }
  baseOverride(providerId: string): string { return this.getString(`base_${providerId}`, ''); }
  async saveSelection(providerId: string, model: string): Promise<void> {
    await this.putString('provider', providerId);
    await this.putString('model', model);
  }
  async saveKey(providerId: string, key: string): Promise<void> {
    // 清洗粘贴脏字符：空白/换行/误带 Bearer 前缀/引号
    const clean: string = key.replace(/\s+/g, '').replace(/^Bearer/i, '').replace(/^["']|["']$/g, '');
    await this.putString(`key_${providerId}`, clean);
  }
  memoryFacts(): string[] {
    const raw: string = this.getString('memory_facts', '[]');
    try { return JSON.parse(raw) as string[]; } catch (e) { return []; }
  }
  async addMemory(fact: string): Promise<void> {
    const facts: string[] = this.memoryFacts();
    if (facts.indexOf(fact) < 0) { facts.push(fact); }
    await this.putString('memory_facts', JSON.stringify(facts));
  }
  notes(): string[] {
    try { return JSON.parse(this.getString('notes', '[]')) as string[]; } catch (e) { return []; }
  }
  async addNote(text: string): Promise<void> {
    const list: string[] = this.notes();
    list.push(text);
    await this.putString('notes', JSON.stringify(list));
  }
}
export const store: Store = new Store();
