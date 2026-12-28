export const PANEL = '[role="tabpanel"]';
export const REVIEW = 'section[aria-labelledby="content-reports-access-review-title"]';

export const randomPassword = (): string => `Aa1-${Cypress._.random(1e12, 1e13)}`;

export const pageOf = (siteKey: string): string => `/jahia/jcontent/${siteKey}/en/apps/contentReportReact-users-groups-accessReview`;

export const openPage = (siteKey: string): void => {
    cy.visit(pageOf(siteKey));
    cy.get('[role="tab"]', {timeout: 30000}).should('have.length', 4);
};

export const openTab = (name: string): Cypress.Chainable => cy.contains('[role="tab"]', name).click();

export const row = (text: string): Cypress.Chainable => cy.contains(`${PANEL} tbody tr`, text);

export const readDownload = (name: string, suffix = ''): Cypress.Chainable<string> => {
    const day = new Date().toISOString().slice(0, 10);
    return cy.readFile(`${Cypress.config('downloadsFolder')}/access-review-${name}-${day}${suffix}.csv`);
};

/** Checks everything of WCAG 2.2 AAA that a program can check. */
export const checkAccessibility = (): void => {
    cy.injectAxe();
    cy.checkA11y(REVIEW, {
        runOnly: {type: 'tag', values: ['wcag2a', 'wcag2aa', 'wcag2aaa', 'wcag21a', 'wcag21aa', 'wcag22aa', 'best-practice']},
        // Off by default in axe
        rules: {'color-contrast-enhanced': {enabled: true}, 'target-size': {enabled: true}}
    }, violations => {
        cy.task('log', violations.map(({id, nodes}) => `${id}: ${nodes.map(node => `${node.target} ${node.failureSummary}`).join(' | ')}`).join('\n'), {log: false});
    });
};
