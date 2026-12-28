import {addUserToGroup, createGroup, createSite, createUser, deleteSite, deleteUser, enableModule, grantRoles} from '@jahia/cypress';
import {checkAccessibility, openPage, openTab, PANEL, randomPassword, readDataAgain, readDownload, REVIEW, row} from '../support/page';

const SITE = 'accessReviewSite';
const EDITOR = 'accessrevieweditor';
const GROUP = 'accessreviewgroup';
const OUTSIDER = 'accessreviewoutsider';
const TOKEN = 'accessreviewtoken';
const OUTSIDE_TOKEN = 'accessreviewoutside';

const cleanUp = () => {
    deleteUser(EDITOR);
    deleteUser(OUTSIDER);
    deleteSite(SITE);
};

describe('Access review of a site', () => {
    before(() => {
        // An earlier run that was stopped can leave its data
        cleanUp();
        createSite(SITE, {templateSet: 'dx-base-demo-templates', serverName: 'access-review.local', locale: 'en'});
        enableModule('content-reports-react', SITE);
        createUser(EDITOR, randomPassword());
        createGroup(GROUP, false, SITE);
        addUserToGroup(EDITOR, GROUP, SITE);
        grantRoles(`/sites/${SITE}`, ['editor'], EDITOR, 'USER');
        grantRoles(`/sites/${SITE}`, ['reviewer'], GROUP, 'GROUP');
        createUser(OUTSIDER, randomPassword());
        grantRoles('/sites/systemsite', ['reviewer'], OUTSIDER, 'USER');
        cy.executeGroovy('createToken.groovy', {USERNAME: OUTSIDER, TOKENNAME: OUTSIDE_TOKEN});
        cy.executeGroovy('createToken.groovy', {USERNAME: EDITOR, TOKENNAME: TOKEN});
        readDataAgain();
    });

    after(() => {
        cy.logout();
        cleanUp();
    });

    beforeEach(() => {
        // One session for all tests: a license can limit the number of logged-in users
        cy.loginAndStoreSession();
        openPage(SITE);
    });

    const read = (siteKey: string, fields: string) => cy.request({
        method: 'POST',
        url: '/modules/graphql',
        headers: {Origin: Cypress.config('baseUrl') as string},
        body: {query: `{admin {contentReportsAccessReview(siteKey: "${siteKey}") {${fields}}}}`}
    }).its('body');

    it('says which site it shows', () => {
        cy.contains('h2', `Access review of the site ${SITE}`).should('be.visible');
        cy.contains(REVIEW, 'Rights that are given outside the site').should('be.visible');
    });

    it('gives no access outside the site, for any role', () => {
        read(SITE, 'roles').then(({data}) => {
            const {roles} = data.admin.contentReportsAccessReview;
            expect(roles).to.include.members(['editor', 'reviewer']);
            expect(roles).not.to.include('#full-administrator');
            const holders = roles.map((role: string, index: number) => `role${index}: holdersOfRole(role: "${role}", limit: 500) {rows {nodePath path}}`);
            read(SITE, holders.join(' ')).then(({data: answer}) => {
                const views: {rows: {nodePath: string, path: string}[]}[] = Object.values(answer.admin.contentReportsAccessReview);
                const rows = views.flatMap(view => view.rows);
                expect(rows).to.have.length.at.least(3);
                rows.forEach(({nodePath, path}) => {
                    expect(`${nodePath}/`.startsWith(`/sites/${SITE}/`), nodePath).to.equal(true);
                    expect(path ?? '').not.to.contain(OUTSIDER);
                    expect(path ?? '').not.to.match(new RegExp(`^/sites/(?!${SITE}/)`));
                });
            });
        });
    });

    it('shows only the accounts of the site and those with a role on it', () => {
        openTab('Unused accounts');
        cy.get(PANEL).find('input[type="checkbox"]').uncheck();
        cy.contains('button', 'Apply').click();

        row(EDITOR).should('be.visible');
        cy.contains(PANEL, OUTSIDER).should('not.exist');
        checkAccessibility();
    });

    it('does not find a user without a role on the site', () => {
        cy.get(PANEL).find('input').type(OUTSIDER);
        cy.contains('button', 'Find').click();

        cy.contains('[role="status"]', 'No user of this site found').should('be.visible');
    });

    ['', 'no-such-site', '..'].forEach(siteKey => {
        it(`gives an error and no data for the site key "${siteKey}"`, () => {
            read(siteKey, 'roles').should(body => {
                expect(body.errors[0].message).to.contain('There is no site with this key');
                expect(body.data?.admin?.contentReportsAccessReview ?? null).to.equal(null);
            });
        });
    });

    it('shows the roles of a user, direct or through a group', () => {
        cy.get(PANEL).find('input').type(EDITOR);
        cy.contains('button', 'Find').click();
        cy.contains(`${PANEL} li button`, EDITOR).click().should('have.attr', 'aria-current', 'true');

        row('editor').should('contain', `/sites/${SITE}`).and('contain', 'Direct').and('contain', 'Granted');
        row('reviewer').should('contain', `/sites/${SITE}/groups/${GROUP}`);
        checkAccessibility();
    });

    it('drops the answer of an older search', () => {
        cy.intercept('POST', '**/modules/graphql', request => {
            if (request.body.variables?.search === 'nobody') {
                request.alias = 'oldSearch';
                request.on('response', response => {
                    response.setDelay(2500);
                });
            }
        });
        cy.get(PANEL).find('input').type('nobody');
        cy.contains('button', 'Find').click();
        cy.get(PANEL).find('input').clear();
        cy.get(PANEL).find('input').type(EDITOR);
        cy.contains('button', 'Find').click();
        cy.contains(`${PANEL} li button`, EDITOR).should('be.visible');
        cy.wait('@oldSearch');

        cy.contains(PANEL, 'No user of this site found').should('not.exist');
        cy.contains(`${PANEL} li button`, EDITOR).should('be.visible');
    });

    it('shows a right that Jahia did not create itself', () => {
        cy.executeGroovy('createExternalEntry.groovy', {SITEKEY: SITE, USERNAME: EDITOR});
        openPage(SITE);
        cy.get(PANEL).find('input').type(EDITOR);
        cy.contains('button', 'Find').click();
        cy.contains(`${PANEL} li button`, EDITOR).click();
        row('editor').should('be.visible');
        // The server does not read the entries twice in a few seconds
        cy.wait(5000);
        cy.contains('button', 'Read again').click();

        row('editor/handmade-access').should('contain', `/sites/${SITE}`);
    });

    it('shows who has a role', () => {
        openTab('By role');
        cy.get(`${PANEL} tbody tr`).should('have.length.at.least', 1);
        cy.contains(`${PANEL} option`, 'Full administrator').should('not.exist');
        cy.get(PANEL).find('select').select('reviewer');

        cy.contains('caption', 'reviewer').should('be.visible');
        row(EDITOR).should('contain', `/sites/${SITE}/groups/${GROUP}`);
        cy.contains(PANEL, OUTSIDER).should('not.exist');
        checkAccessibility();
    });

    it('shows the API tokens and exports them without their secret', () => {
        openTab('API tokens');
        row(TOKEN).should('contain', 'Never expires').and('contain', EDITOR);
        cy.contains(PANEL, OUTSIDE_TOKEN).should('not.exist');
        checkAccessibility();
        cy.contains('button', 'Export').click();

        readDownload(`site-${SITE}-api-tokens`).then((csv: string) => {
            const lines = csv.split('\n');
            expect(lines[0]).to.equal('owner,name,state,to review,created,expires,scopes,owner locked');
            const token = lines.filter(line => line.includes(`,${TOKEN},ACTIVE,NO_EXPIRATION,`));
            expect(token).to.have.length(1);
            expect(token[0].split(',')).to.have.length(8);
        });
    });
});
