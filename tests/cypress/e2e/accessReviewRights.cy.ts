import {createSite, createUser, deleteSite, deleteUser, enableModule, grantRoles} from '@jahia/cypress';
import {pageOf, randomPassword, REVIEW, SERVER_PAGE} from '../support/page';

const SITE = 'accessReviewRightsSite';
const SITE_ADMIN = 'accessreviewsiteadmin';
const FIELDS = [
    'roles',
    'users(search: "root")',
    'rolesOfUser(userPath: "/users/root") {total}',
    'holdersOfRole(role: "editor") {total}',
    'accounts {total}',
    'apiTokens {total}'
];
const password = randomPassword();

const cleanUp = () => {
    cy.executeGroovy('deleteLogins.groovy', {USERNAME: SITE_ADMIN});
    deleteUser(SITE_ADMIN);
    deleteSite(SITE);
};

describe('Access review for a site administrator', () => {
    before(() => {
        // An earlier run that was stopped can leave its data
        cleanUp();
        createSite(SITE, {templateSet: 'dx-base-demo-templates', serverName: 'access-review-rights.local', locale: 'en'});
        enableModule('content-reports-react', SITE);
        createUser(SITE_ADMIN, password);
        grantRoles(`/sites/${SITE}`, ['site-administrator'], SITE_ADMIN, 'USER');
    });

    beforeEach(() => {
        // One session for all tests: a license can limit the number of logged-in users
        cy.loginAndStoreSession(SITE_ADMIN, password);
    });

    after(() => {
        cy.logout();
        cleanUp();
    });

    it('is not in the menu', () => {
        // The page of another report: its place in the menu is then open
        cy.visit(`/jahia/jcontent/${SITE}/en/apps/contentReportReact-wipContent`);

        cy.contains('Work in progress', {timeout: 30000}).should('exist');
        cy.contains('Users & Groups').should('not.exist');
        cy.contains('Access review').should('not.exist');
    });

    it('shows no data at its address', () => {
        cy.visit(pageOf(SITE));

        cy.contains('Additional', {timeout: 30000}).should('be.visible');
        // The menu of the site is there: the page of the address was chosen too
        cy.contains('Content Reports', {timeout: 30000}).should('be.visible');
        cy.get(REVIEW).should('not.exist');
    });

    it('shows no data at the address of the page of the server', () => {
        cy.visit(SERVER_PAGE);

        cy.get('nav, [role="navigation"], [role="alert"], h1, h2', {timeout: 30000}).should('exist');
        // The page gets time to load
        cy.wait(3000);
        cy.get(REVIEW).should('not.exist');
    });

    FIELDS.forEach(field => ['', `(siteKey: "${SITE}")`].forEach(scope => {
        it(`gets no answer from the server for ${field.split(/\W/)[0]} of ${scope ? 'the site' : 'the server'}`, () => {
            cy.request({
                method: 'POST',
                url: '/modules/graphql',
                headers: {Origin: Cypress.config('baseUrl') as string},
                body: {query: `{admin {contentReportsAccessReview${scope} {${field}}}}`}
            }).its('body').should(body => {
                expect(body.errors[0].message).to.equal('Permission denied');
                expect(body.data?.admin?.contentReportsAccessReview ?? null).to.equal(null);
            });
        });
    }));
});
