/** Fichiers .html embarqués en texte par wrangler */
declare module '*.html' {
  const text: string
  export default text
}
