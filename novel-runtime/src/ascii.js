/** Text goes in and out of the engine as ASCII, since it loses other characters on the way. */
export const toAscii = value =>
  JSON.stringify(value).replace(
    /[\u007f-\uffff]/g,
    character => `\\u${character.charCodeAt(0).toString(16).padStart(4, '0')}`,
  );
