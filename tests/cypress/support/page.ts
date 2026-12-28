export const PANEL = '[role="tabpanel"]';
export const REVIEW = 'section[aria-labelledby="content-reports-access-review-title"]';

export const randomPassword = (): string => `Aa1-${Cypress._.random(1e12, 1e13)}`;

export const pageOf = (siteKey: string): string => `/jahia/jcontent/${siteKey}/en/apps/contentReportReact-users-groups-accessReview`;

/** The page of the whole server. */
export const SERVER_PAGE = '/jahia/administration/contentReportReact-accessReview';

const open = (address: string): void => {
    cy.visit(address);
    cy.get('[role="tab"]', {timeout: 30000}).should('have.length', 4);
};

export const openPage = (siteKey: string): void => open(pageOf(siteKey));

export const openServerPage = (): void => open(SERVER_PAGE);

/** The server keeps the data for one minute, and another reader can have read it before the test wrote its own. */
export const readDataAgain = (): void => {
    // The server does not read the data twice in 5 seconds
    cy.wait(5000);
    cy.loginAndStoreSession();
    cy.request({
        method: 'POST',
        url: '/modules/graphql',
        headers: {Origin: Cypress.config('baseUrl') as string},
        body: {query: '{admin {contentReportsAccessReview(refresh: true) {roles accounts {total}}}}'}
    }).its('body.data.admin.contentReportsAccessReview.accounts.total').should('be.greaterThan', 0);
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
