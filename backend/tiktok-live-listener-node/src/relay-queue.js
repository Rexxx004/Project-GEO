/**
 * Bounded, ordered delivery of TikTok LIVE events to the GEOZEN relay.
 * A transient relay timeout must not silently discard an event or reorder
 * later events ahead of it.
 */
export class RelayEventQueue {
  #queue = [];
  #worker = null;
  #maxPending;
  #attempts;
  #retryDelayMs;
  #deliver;
  #onDelivered;
  #onFailure;
  #accepted = 0;
  #delivered = 0;
  #failed = 0;
  #rejected = 0;

  constructor({
    maxPending = 512,
    attempts = 3,
    retryDelayMs = 300,
    deliver,
    onDelivered = () => {},
    onFailure = () => {}
  }) {
    if (!Number.isSafeInteger(maxPending) || maxPending < 1) throw new RangeError("maxPending must be a positive integer");
    if (!Number.isSafeInteger(attempts) || attempts < 1 || attempts > 10) throw new RangeError("attempts must be between 1 and 10");
    if (!Number.isFinite(retryDelayMs) || retryDelayMs < 0 || retryDelayMs > 30_000) throw new RangeError("retryDelayMs is invalid");
    if (typeof deliver !== "function") throw new TypeError("deliver must be a function");
    this.#maxPending = maxPending;
    this.#attempts = attempts;
    this.#retryDelayMs = retryDelayMs;
    this.#deliver = deliver;
    this.#onDelivered = onDelivered;
    this.#onFailure = onFailure;
  }

  enqueue(value) {
    if (this.#queue.length >= this.#maxPending) {
      this.#rejected += 1;
      return false;
    }
    this.#queue.push(value);
    this.#accepted += 1;
    void this.#drain();
    return true;
  }

  async #drain() {
    if (this.#worker) return this.#worker;
    this.#worker = (async () => {
      while (this.#queue.length > 0) {
        const value = this.#queue.shift();
        let lastError = null;
        for (let attempt = 1; attempt <= this.#attempts; attempt += 1) {
          try {
            await this.#deliver(value);
            this.#delivered += 1;
            this.#onDelivered(value);
            lastError = null;
            break;
          } catch (error) {
            lastError = error instanceof Error ? error : new Error(String(error));
            if (attempt < this.#attempts && this.#retryDelayMs > 0) {
              await new Promise(resolve => setTimeout(resolve, this.#retryDelayMs * attempt));
            }
          }
        }
        if (lastError) {
          this.#failed += 1;
          try { this.#onFailure(lastError, value); } catch {}
        }
      }
    })().finally(() => {
      this.#worker = null;
      if (this.#queue.length > 0) void this.#drain();
    });
    return this.#worker;
  }

  async idle() {
    while (this.#worker || this.#queue.length > 0) {
      const active = this.#worker;
      if (active) await active;
      else await Promise.resolve();
    }
  }

  metrics() {
    return {
      pending: this.#queue.length,
      processing: Boolean(this.#worker),
      accepted: this.#accepted,
      delivered: this.#delivered,
      failed: this.#failed,
      rejected: this.#rejected
    };
  }
}
